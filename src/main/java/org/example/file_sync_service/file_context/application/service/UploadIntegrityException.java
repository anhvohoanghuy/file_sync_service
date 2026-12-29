package org.example.file_sync_service.file_context.application.service;
import org.example.file_sync_service.common.exception.AppException;
import org.example.file_sync_service.common.exception.ErrorType;
public final class UploadIntegrityException extends AppException {
 public UploadIntegrityException(String code,String message){super(code,message,ErrorType.CONFLICT);}
}
