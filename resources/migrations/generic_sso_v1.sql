--liquibase formatted sql

--changeset metabase:generic_sso_v1
--comment Add sso_source column to core_user table for generic SSO integration

-- Add sso_source column to track SSO provider
ALTER TABLE core_user 
ADD COLUMN sso_source VARCHAR(32);

-- Create index for faster lookups
CREATE INDEX idx_core_user_sso_source ON core_user(sso_source);

-- Update existing SSO users to have sso_source = 'generic' if they were created via SSO
-- (This assumes existing SSO users have is_sso_user = true)
UPDATE core_user 
SET sso_source = 'generic' 
WHERE is_sso_user = true AND sso_source IS NULL;

--changeset metabase:generic_sso_v2
--comment Add SSO settings to the settings table

-- Insert default SSO settings
INSERT INTO setting (key, value, type, display_name, description, placeholder, required, default, allow_values, on_change)
VALUES 
('sso-enabled', 'false', 'boolean', 'SSO Enabled', 'Enable generic SSO integration', NULL, false, 'false', NULL, NULL),
('sso-type', NULL, 'keyword', 'SSO Type', 'SSO type: ''oidc'' or ''saml''', NULL, false, NULL, '["oidc","saml"]', NULL),
('sso-identity-provider-uri', NULL, 'string', 'Identity Provider URI', 'Identity Provider URI (e.g., https://login.microsoftonline.com/<tenant>/v2.0)', 'https://idp.example.com', false, NULL, NULL, NULL),
('sso-client-id', NULL, 'string', 'Client ID', 'OIDC Client ID', NULL, false, NULL, NULL, NULL),
('sso-client-secret', NULL, 'string', 'Client Secret', 'OIDC Client Secret', NULL, false, NULL, NULL, NULL),
('sso-user-provisioning', 'true', 'boolean', 'User Provisioning', 'Automatically provision new users from SSO', NULL, false, 'true', NULL, NULL),
('sso-group-sync', 'false', 'boolean', 'Group Sync', 'Synchronize user groups from SSO claims', NULL, false, 'false', NULL, NULL),
('saml-idp-cert', NULL, 'string', 'SAML IdP Certificate', 'SAML IdP certificate (Base64 without headers)', NULL, false, NULL, NULL, NULL),
('saml-sp-entity-id', 'metabase', 'string', 'SAML SP Entity ID', 'SAML Service Provider Entity ID', NULL, false, 'metabase', NULL, NULL)
ON CONFLICT (key) DO NOTHING;
