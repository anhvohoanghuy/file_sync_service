vault {
  address = "https://vault:8200"
  ca_cert = "/agent/ca.crt"
}
auto_auth {
  method "approle" {
    mount_path = "auth/approle"
    config = {
      role_id_file_path = "/agent/credentials/role_id"
      secret_id_file_path = "/agent/credentials/secret_id"
      remove_secret_id_file_after_reading = false
    }
  }
}
template_config {
  static_secret_render_interval = "30s"
  exit_on_retry_failure = true
}
template {
  source = "/agent/env.ctmpl"
  destination = "/run/relay-secrets/app.b64"
  perms = "0400"
  backup = false
  error_on_missing_key = true
}
