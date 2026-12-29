proxy_http_version 1.1;
proxy_set_header Connection "";
proxy_set_header Host $host;
proxy_set_header X-Real-IP $remote_addr;
proxy_set_header X-Forwarded-For $remote_addr;
proxy_set_header X-Forwarded-Host $host;
proxy_set_header X-Forwarded-Proto $gateway_public_scheme;
proxy_set_header Forwarded "";
proxy_set_header CF-Connecting-IP "";
proxy_set_header True-Client-IP "";
proxy_set_header X-Internal-Token "";
proxy_request_buffering off;
proxy_buffering off;
proxy_max_temp_file_size 0;
proxy_connect_timeout 5s;
proxy_send_timeout 600s;
proxy_read_timeout 600s;
proxy_next_upstream off;

# Keep admin redirects relative so local testing ports and public HTTPS origin are preserved.
proxy_redirect ~^https?://[^/]+(/admin(?:[/?].*)?)$ $1;
absolute_redirect off;
