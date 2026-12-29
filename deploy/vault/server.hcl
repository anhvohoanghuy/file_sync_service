ui = true
disable_mlock = true
api_addr = "https://vault:8200"
cluster_addr = "https://vault:8201"
storage "raft" {
  path = "/vault/file"
  node_id = "relay-vault-lab"
}
listener "tcp" {
  address = "0.0.0.0:8200"
  cluster_address = "0.0.0.0:8201"
  tls_cert_file = "/vault/tls/vault.crt"
  tls_key_file = "/vault/tls/vault.key"
  tls_min_version = "tls12"
}
log_level = "info"
