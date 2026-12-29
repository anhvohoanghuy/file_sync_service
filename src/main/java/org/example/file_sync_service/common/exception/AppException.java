package org.example.file_sync_service.common.exception;
public class AppException extends RuntimeException {
  private final String code;
  private final ErrorType type;
  public AppException(String code,String message,ErrorType type){super(message);this.code=code;this.type=type;}
  public String getCode(){return code;}
  public ErrorType getType(){return type;}
}
