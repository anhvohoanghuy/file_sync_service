package org.example.file_sync_service.security;
import java.util.*;
/** Claims verified locally against RSA signature and current Redis session. */
public record FilePrincipal(UUID id,Set<String> roles,Set<String> permissions){
 public FilePrincipal{roles=Set.copyOf(roles);permissions=Set.copyOf(permissions);}
 public UUID getId(){return id;}
}