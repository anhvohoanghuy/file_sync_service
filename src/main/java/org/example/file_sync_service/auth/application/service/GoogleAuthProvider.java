package org.example.file_sync_service.auth.application.service;
import lombok.RequiredArgsConstructor;
import io.github.anhvohoanghuy.identityauth.auth.application.TokenService;
import io.github.anhvohoanghuy.identityauth.auth.application.dto.*;
import org.example.file_sync_service.auth.application.port.*;
import io.github.anhvohoanghuy.identityauth.auth.application.port.*;
import io.github.anhvohoanghuy.identityauth.identity_context.application.api.*;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
@Component("GOOGLE") @RequiredArgsConstructor
public class GoogleAuthProvider implements IAuthProvider {
 private final GoogleTokenVerifier verifier;
 private final GoogleLoginChallenges challenges;
 private final GoogleIdentityAccess accounts;
 private final TokenService tokens;
 @Override @Transactional public AuthResponse authenticate(AuthRequest req){
  var google=verifier.verify(req.getOathToken(),req.getNonce());challenges.consume(req.getNonce());
  return tokens.generateAccessToken(accounts.loginOrRegister(google).principal(),req.getMetadata());
 }
}