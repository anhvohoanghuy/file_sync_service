package org.example.file_sync_service.security;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.security.KeyFactory;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.*;
import io.jsonwebtoken.*;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {
 private final JwtParser parser;
 private final org.example.file_sync_service.account.application.AccountAccess accounts;
 public JwtAuthenticationFilter(@Value("${jwt.public-key-base64}") String key,@Value("${jwt.issuer}") String issuer,@Value("${jwt.audience}") String audience,org.example.file_sync_service.account.application.AccountAccess accounts){
  this.accounts=accounts;
  try{
   var publicKey=(RSAPublicKey)KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(key)));
   if(publicKey.getModulus().bitLength()<2048||issuer.isBlank()||audience.isBlank())throw new IllegalArgumentException();
   parser=Jwts.parser().verifyWith(publicKey).requireIssuer(issuer).requireAudience(audience).build();
  }catch(Exception e){throw new IllegalStateException("JWT public key must be supplied through environment (RSA 2048+)",e);}
 }
 @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain)throws IOException,ServletException{
  String header=request.getHeader("Authorization");
  if(header!=null&&header.startsWith("Bearer ")&&header.length()<8192){
   try{
    var jwt=parser.parseSignedClaims(header.substring(7));
    if(!"RS256".equals(jwt.getHeader().getAlgorithm())||jwt.getPayload().getExpiration()==null||!"ACCESS".equals(jwt.getPayload().get("tokenType",String.class)))throw new JwtException("Not an access token");
    UUID user=UUID.fromString(jwt.getPayload().getSubject());
    Object value=jwt.getPayload().get("ver"); if(!(value instanceof Number version)||version.longValue()<0||version.doubleValue()!=version.longValue())throw new JwtException("Invalid token version");
    UUID sid=UUID.fromString(jwt.getPayload().get("sid",String.class));UUID jti=UUID.fromString(jwt.getPayload().getId());accounts.requireSession(user,version.longValue(),sid,jti);
        var roles=claimStrings(jwt.getPayload().get("roles"));var permissions=claimStrings(jwt.getPayload().get("permissions"));
    var authorities=new ArrayList<org.springframework.security.core.GrantedAuthority>();
    roles.forEach(r->authorities.add(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_"+r)));
    permissions.forEach(p->authorities.add(new org.springframework.security.core.authority.SimpleGrantedAuthority("PERMISSION_"+p)));
    SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(new FilePrincipal(user,roles,permissions),null,authorities));
   }catch(org.example.file_sync_service.common.exception.AppException e){
    response.setStatus(org.springframework.http.HttpStatus.valueOf(e.getType().name()).value());response.setContentType("application/json");response.getWriter().write("{\"code\":\""+e.getCode()+"\",\"message\":\"Account access denied\"}");return;
   }catch(JwtException|IllegalArgumentException|NullPointerException e){SecurityContextHolder.clearContext();}
  }
  chain.doFilter(request,response);
 }
 private Set<String> claimStrings(Object raw){
  if(raw==null)return Set.of();
  if(!(raw instanceof Collection<?> values)||values.size()>300)throw new JwtException("Invalid authorization claims");
  var result=new HashSet<String>();
  for(Object value:values){if(!(value instanceof String str)||str.isBlank()||str.length()>250)throw new JwtException("Invalid authorization claim");result.add(str);}
  return result;
 }
}