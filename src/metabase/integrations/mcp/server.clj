;; Copyright (c) 2024 Metabase contributors
;; This file is part of Metabase, licensed under the GNU Affero General Public License v3.
;; See the LICENSE-AGPL.txt file in the root directory for details.

(ns metabase.integrations.mcp.server
  "MCP (Model Context Protocol) server implementation for Metabase.
   Provides SSE-based streaming and JSON-RPC 2.0 interface for AI agents."
  (:require
   [clojure.core.async :as a]
   [clojure.data.json :as json]
   [clojure.string :as str]
   [metabase.integrations.mcp.auth :as mcp-auth]
   [metabase.integrations.mcp.tools :as mcp-tools]
   [metabase.util :as u]
   [metabase.util.i18n :refer [deferred-tru tru]]
   [metabase.util.log :as log]
   [ring.util.response :as response])
  (:import
   [java.io IOException]
   [java.util UUID]))

;;; ============================================================
;;; MCP Protocol Constants
;;; ============================================================

(def ^:private mcp-version "2024-11-05")
(def ^:private protocol-version "2024-11-05")

;;; ============================================================
;;; SSE (Server-Sent Events) Transport
;;; ============================================================

(defn- sse-event
  "Create SSE event string."
  [event data]
  (str "event: " event "\n"
       "data: " (json/write-str data) "\n\n"))

(defn- mcp-sse-body
  "Create SSE response body for MCP connection."
  [session]
  (let [ch (a/chan 1024)
        
        ;; Send initialization event
        init-event {:type "initialization"
                    :protocolVersion protocol-version
                    :serverVersion mcp-version
                    :capabilities {:tools {:listChanged true}
                                   :resources {:listChanged true}
                                   :logging {:logMessage true}}}
        
        ;; Send tools list
        tools-event {:type "tools/list"
                     :tools (mcp-tools/get-tools)}]
    
    ;; Write initial events
    (a/go
      (a/>! ch (sse-event "message" init-event))
      (a/>! ch (sse-event "message" tools-event)))
    
    ;; Return streaming body
    (reify
      java.io.Closeable
      (close [_]
        (a/close! ch))
      
      clojure.lang.IFn
      (invoke [_ output-stream]
        (try
          (loop []
            (when-let [event (a/<!! ch)]
              (.write output-stream (.getBytes event "UTF-8"))
              (.flush output-stream)
              (recur)))
          (catch IOException e
            (log/debugf e "SSE connection closed: %s" (.getMessage e)))
          (finally
            (a/close! ch)))))))

;;; ============================================================
;;; JSON-RPC 2.0 Handler
;;; ============================================================

(defn- parse-json-rpc
  "Parse JSON-RPC 2.0 request."
  [body]
  (try
    (let [request (json/read-str body :key-fn keyword)]
      (when-not (and (string? (:jsonrpc request))
                     (= "2.0" (:jsonrpc request))
                     (string? (:method request))
                     (or (nil? (:id request))
                         (string? (:id request))
                         (integer? (:id request))))
        (throw (ex-info "Invalid JSON-RPC 2.0 request" {:request request})))
      request)
    (catch Exception e
      (throw (ex-info "Failed to parse JSON-RPC request" {:error e})))))

(defn- create-error-response
  "Create JSON-RPC error response."
  [id code message data]
  {:jsonrpc "2.0"
   :id id
   :error {:code code
           :message message
           :data data}})

(defn- create-success-response
  "Create JSON-RPC success response."
  [id result]
  {:jsonrpc "2.0"
   :id id
   :result result})

(defn- handle-json-rpc-method
  "Handle JSON-RPC method call."
  [session method params]
  (case method
    "tools/list"
    (create-success-response nil {:tools (mcp-tools/get-tools)})
    
    "tools/call"
    (let [tool-name (:toolName params)
          arguments (:arguments params)]
      (if-let [tool (mcp-tools/get-tool tool-name)]
        (try
          (let [result (mcp-tools/call-tool session tool-name arguments)]
            (create-success-response nil {:content [{:type "text"
                                                     :text (json/write-str result)}]}))
          (catch Exception e
            (create-error-response nil -32603 
                                  (str "Tool execution failed: " (.getMessage e))
                                  {:error (ex-data e)})))
        (create-error-response nil -32601 
                              (str "Tool not found: " tool-name)
                              nil)))
    
    "ping"
    (create-success-response nil {:message "pong"})
    
    ;; Unknown method
    (create-error-response nil -32601 
                          (str "Method not found: " method)
                          nil)))

(defn handle-json-rpc
  "Handle JSON-RPC 2.0 request."
  [session request-body]
  (try
    (let [rpc-request (parse-json-rpc request-body)
          method (:method rpc-request)
          params (:params rpc-request)
          id (:id rpc-request)]
      
      (log/debugf "MCP JSON-RPC request: %s %s" method (pr-str params))
      
      (let [response (handle-json-rpc-method session method params)]
        (assoc response :id id)))
    
    (catch Exception e
      (log/errorf e "MCP JSON-RPC error: %s" (.getMessage e))
      (create-error-response nil -32600 
                            (str "Parse error: " (.getMessage e))
                            {:error (ex-data e)}))))

;;; ============================================================
;;; Ring Handlers
;;; ============================================================

(defn sse-handler
  "SSE handler for MCP connections.
   Establishes long-lived SSE stream for tool notifications."
  [request]
  (try
    (let [session (mcp-auth/validate-mcp-session! request)]
      {:status  200
       :headers {"Content-Type"  "text/event-stream"
                 "Cache-Control" "no-cache"
                 "Connection"    "keep-alive"
                 "X-Accel-Buffering" "no"}  ; Disable nginx buffering
       :body    (mcp-sse-body session)})
    (catch Exception e
      (let [data (ex-data e)]
        (if (= 401 (:status-code data))
          {:status 401
           :headers {"Content-Type" "application/json"}
           :body (json/write-str {:error "Unauthorized"
                                  :message "Invalid or missing session token"})}
          {:status 500
           :headers {"Content-Type" "application/json"}
           :body (json/write-str {:error "Internal server error"
                                  :message (.getMessage e)})})))))

(defn message-handler
  "JSON-RPC 2.0 handler for MCP tool calls."
  [request]
  (try
    (let [session (mcp-auth/validate-mcp-session! request)
          body (slurp (:body request))
          response (handle-json-rpc session body)]
      
      {:status 200
       :headers {"Content-Type" "application/json"}
       :body (json/write-str response)})
    
    (catch Exception e
      (let [data (ex-data e)]
        (if (= 401 (:status-code data))
          {:status 401
           :headers {"Content-Type" "application/json"}
           :body (json/write-str {:error "Unauthorized"
                                  :message "Invalid or missing session token"})}
          {:status 500
           :headers {"Content-Type" "application/json"}
           :body (json/write-str {:error "Internal server error"
                                  :message (.getMessage e)})})))))

;;; ============================================================
;;; Public API
;;; ============================================================

(defn get-mcp-info
  "Get MCP server information."
  []
  {:version mcp-version
   :protocolVersion protocol-version
   :capabilities {:tools {:listChanged true}
                  :resources {:listChanged true}
                  :logging {:logMessage true}}})

(comment
  ;; Example SSE response
  (sse-handler {:headers {"authorization" "Bearer token"}})
  
  ;; Example JSON-RPC request
  (handle-json-rpc {}
                   (json/write-str
                    {:jsonrpc "2.0"
                     :method "tools/call"
                     :params {:toolName "run_query"
                              :arguments {:card_id 42}}
                     :id "req-1"})))
