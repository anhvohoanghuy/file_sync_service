package org.example.file_sync_service.file_context.application.service;
import io.github.anhvohoanghuy.identityauth.common.exception.AppException;
import io.github.anhvohoanghuy.identityauth.common.exception.ErrorType;
public final class UploadIntegrityException extends AppException {
 public UploadIntegrityException(String code,String message){super(code,message,ErrorType.CONFLICT);}
}
