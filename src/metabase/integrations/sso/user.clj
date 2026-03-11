;; Copyright (c) 2024 Metabase contributors
;; This file is part of Metabase, licensed under the GNU Affero General Public License v3.
;; See the LICENSE-AGPL.txt file in the root directory for details.

(ns metabase.integrations.sso.user
  "User provisioning and group synchronization for SSO integration."
  (:require
   [metabase.api.common :as api]
   [metabase.email :as email]
   [metabase.models.permissions-group :as perms-group]
   [metabase.models.permissions-group-membership :as perms-group-membership]
   [metabase.models.user :as user]
   [metabase.public-settings :as public-settings]
   [metabase.util :as u]
   [metabase.util.i18n :refer [deferred-tru tru]]
   [metabase.util.log :as log]
   [toucan2.core :as t2]))

;;; ============================================================
;;; User Provisioning
;;; ============================================================

(defn- normalize-email
  "Normalize email address (lowercase, trim)."
  [email]
  (some-> email str/trim str/lower-case))

(defn- create-user!
  "Create new user from SSO claims."
  [{:keys [email first-name last-name]}]
  (let [email (normalize-email email)]
    (when-not email
      (throw (ex-info "Email is required for user provisioning" {})))
    
    (log/infof "Creating new SSO user: %s" email)
    
    (let [user (t2/insert-returning-instance! user/User
                {:email        email
                 :first_name   first-name
                 :last_name    last-name
                 :is_active    true
                 :is_sso_user  true
                 :sso_source   :generic
                 :date_joined  (u.date/now)})]
      
      ;; Add to default group
      (when-let [default-group (perms-group/all-users)]
        (t2/insert! perms-group-membership/PermissionsGroupMembership
          {:user_id  (:id user)
           :group_id (:id default-group)}))
      
      ;; Send admin notification email if configured
      (when (public-settings/send-new-sso-user-admin-email?)
        (email/send-new-sso-user-admin-email! user))
      
      user)))

(defn- update-user!
  "Update existing user from SSO claims."
  [existing-user {:keys [first-name last-name]}]
  (let [updates {:first_name first-name
                 :last_name  last-name
                 :is_active  true}]
    
    ;; Only update if something changed
    (when (or (and first-name (not= first-name (:first_name existing-user)))
              (and last-name (not= last-name (:last_name existing-user)))
              (not (:is_active existing-user)))
      
      (log/infof "Updating SSO user: %s" (:email existing-user))
      (t2/update! user/User (:id existing-user) updates))
    
    existing-user))

(defn provision-user
  "Provision or update user from SSO claims.
   Returns user instance."
  [claims sync-groups?]
  (let [email (normalize-email (:email claims))
        existing-user (when email
                        (t2/select-one user/User :email email))]
    
    (if existing-user
      (do
        (update-user! existing-user claims)
        (when sync-groups?
          (sync-group-memberships! existing-user (:groups claims [])))
        existing-user)
      (let [new-user (create-user! claims)]
        (when (and sync-groups? new-user)
          (sync-group-memberships! new-user (:groups claims [])))
        new-user))))

;;; ============================================================
;;; Group Synchronization
;;; ============================================================

(defn- find-or-create-group!
  "Find or create permissions group by name."
  [group-name]
  (or (t2/select-one perms-group/PermissionsGroup :name group-name)
      (do
        (log/infof "Creating new group from SSO: %s" group-name)
        (t2/insert-returning-instance! perms-group/PermissionsGroup
          {:name group-name}))))

(defn sync-group-memberships!
  "Synchronize user's group memberships from SSO claims.
   Removes from groups not in claims, adds to groups in claims."
  [user sso-groups]
  (let [user-id (:id user)
        
        ;; Get current group memberships
        current-memberships (t2/select perms-group-membership/PermissionsGroupMembership
                              :user_id user-id)
        current-group-ids (set (map :group_id current-memberships))
        
        ;; Get or create groups from SSO claims
        sso-group-ids (set
                       (keep (fn [group-name]
                               (when-let [group (find-or-create-group! group-name)]
                                 (:id group)))
                             sso-groups))
        
        ;; Groups to add
        groups-to-add (remove current-group-ids sso-group-ids)
        
        ;; Groups to remove (except default/all-users group)
        default-group-id (:id (perms-group/all-users))
        groups-to-remove (filter #(and (not= % default-group-id)
                                       (not (contains? sso-group-ids %)))
                                 current-group-ids)]
    
    ;; Add to new groups
    (doseq [group-id groups-to-add]
      (t2/insert! perms-group-membership/PermissionsGroupMembership
        {:user_id  user-id
         :group_id group-id}))
    
    ;; Remove from old groups
    (when (seq groups-to-remove)
      (t2/delete! perms-group-membership/PermissionsGroupMembership
        :user_id user-id
        :group_id [:in groups-to-remove]))
    
    {:added (count groups-to-add)
     :removed (count groups-to-remove)}))

;;; ============================================================
;;; User Lookup Utilities
;;; ============================================================

(defn find-user-by-email
  "Find user by email (case-insensitive)."
  [email]
  (when-let [email (normalize-email email)]
    (t2/select-one user/User :email email)))

(defn is-sso-user?
  "Check if user was created via SSO."
  [user]
  (or (:is_sso_user user)
      (= :generic (:sso_source user))))

(defn deactivate-user!
  "Deactivate SSO user (mark as inactive)."
  [user]
  (t2/update! user/User (:id user) {:is_active false}))

(comment
  ;; Example usage
  (provision-user {:email "user@example.com"
                   :first-name "John"
                   :last-name "Doe"
                   :groups ["analysts" "managers"]}
                  true)
  
  (sync-group-memberships!
   {:id 1}
   ["analysts" "developers"]))
