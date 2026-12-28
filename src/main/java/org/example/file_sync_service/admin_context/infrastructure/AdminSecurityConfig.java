package org.example.file_sync_service.admin_context.infrastructure;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import io.github.anhvohoanghuy.identityauth.auth.infrastructure.security.JwtAuthenticationFilter;
@Configuration
public class AdminSecurityConfig {
 @Bean @Order(1) public SecurityFilterChain adminChain(HttpSecurity http,
  @Value("${app.admin.username:}") String username,@Value("${app.admin.password:}") String password) throws Exception {
  http.securityMatcher("/admin","/admin/**").httpBasic(x->x.disable())
    .headers(h->h.contentSecurityPolicy(c->c.policyDirectives("default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'"))
    .referrerPolicy(r->r.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER)));
  if(username.isBlank()&&password.isBlank())return http.authorizeHttpRequests(x->x.anyRequest().denyAll()).build();
  if(!username.matches("[A-Za-z0-9._-]{1,64}")||password.getBytes(StandardCharsets.UTF_8).length<16||password.getBytes(StandardCharsets.UTF_8).length>72)
   throw new IllegalStateException("Admin env credentials require username and 16-72 byte password");
  http.authenticationManager(new ProviderManager(new Credentials(username,password)))
    .sessionManagement(s->s.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED).sessionFixation(f->f.changeSessionId()))
    .exceptionHandling(e->e.accessDeniedHandler((req,res,ex)->{res.setStatus(403);res.setContentType("application/json");res.getWriter().write("{\"code\":\"ADMIN_FORBIDDEN\",\"message\":\"Access denied\"}");}).defaultAuthenticationEntryPointFor((req,res,ex)->res.setStatus(401),req->req.getServletPath().startsWith("/admin/api/")))
    .authorizeHttpRequests(x->x.requestMatchers("/admin/login").permitAll().anyRequest().hasRole("OPS_ADMIN"))
    .formLogin(f->f.loginPage("/admin/login").loginProcessingUrl("/admin/login").defaultSuccessUrl("/admin",true).failureUrl("/admin/login?error").permitAll())
    .logout(l->l.logoutUrl("/admin/logout").logoutSuccessUrl("/admin/login?logout").invalidateHttpSession(true).clearAuthentication(true).deleteCookies("JSESSIONID"));
  return http.build();
 }
 // Shared JWT filter is explicitly inserted in the regular API chain, never servlet-global.
 @Bean public FilterRegistrationBean<JwtAuthenticationFilter> jwtRegistration(JwtAuthenticationFilter filter){
  FilterRegistrationBean<JwtAuthenticationFilter> bean=new FilterRegistrationBean<>(filter);bean.setEnabled(false);return bean;
 }
 private static final class Credentials implements AuthenticationProvider{
  private final String user,hash;private final BCryptPasswordEncoder encoder=new BCryptPasswordEncoder(12);
  private Instant window=Instant.EPOCH;private int failures;
  Credentials(String user,String password){this.user=user;this.hash=encoder.encode(password);}
  @Override public synchronized Authentication authenticate(Authentication a){
   Instant now=Instant.now();if(now.isAfter(window.plusSeconds(60))){window=now;failures=0;}
   if(failures>=8)throw new BadCredentialsException("Invalid credentials or temporarily limited");
   String name=a.getName(),raw=a.getCredentials()==null?"":a.getCredentials().toString();
   boolean usernameOk=MessageDigest.isEqual(user.getBytes(StandardCharsets.UTF_8),name.getBytes(StandardCharsets.UTF_8));
   boolean passwordOk=raw.getBytes(StandardCharsets.UTF_8).length<=72&&encoder.matches(raw,hash);
   if(!usernameOk||!passwordOk){failures++;throw new BadCredentialsException("Invalid credentials or temporarily limited");}
   failures=0;return UsernamePasswordAuthenticationToken.authenticated(user,null,List.of(new SimpleGrantedAuthority("ROLE_OPS_ADMIN")));
  }
  @Override public boolean supports(Class<?> t){return UsernamePasswordAuthenticationToken.class.isAssignableFrom(t);}
 }
}
