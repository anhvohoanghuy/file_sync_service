package org.example.file_sync_service.security;
import java.util.List;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
@Configuration
public class InternalSecurityConfig {
 @Bean @Order(0) SecurityFilterChain internalChain(HttpSecurity http,@Value("${services.internal-token}")String token)throws Exception{
  if(token.getBytes(StandardCharsets.UTF_8).length<32)throw new IllegalStateException("INTERNAL_SERVICE_TOKEN requires at least 32 bytes");
  return http.securityMatcher("/internal/**").csrf(c->c.disable()).sessionManagement(s->s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
    .httpBasic(c->c.disable()).formLogin(c->c.disable()).authorizeHttpRequests(a->a.anyRequest().hasRole("INTERNAL")).addFilterBefore(new OncePerRequestFilter(){
       protected void doFilterInternal(jakarta.servlet.http.HttpServletRequest req,jakarta.servlet.http.HttpServletResponse res,jakarta.servlet.FilterChain chain)throws jakarta.servlet.ServletException,java.io.IOException{
        var all=java.util.Collections.list(req.getHeaders("X-Internal-Token"));
        if(all.size()!=1||!MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8),all.get(0).getBytes(StandardCharsets.UTF_8))){res.setStatus(403);return;}
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated("internal",null,List.of(new SimpleGrantedAuthority("ROLE_INTERNAL"))));chain.doFilter(req,res);
       }
    },UsernamePasswordAuthenticationFilter.class).build();
 }
}