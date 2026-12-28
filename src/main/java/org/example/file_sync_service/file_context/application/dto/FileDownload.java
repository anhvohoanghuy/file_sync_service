package org.example.file_sync_service.file_context.application.dto;
import java.io.InputStream;
public record FileDownload(String fileName,long size,InputStream content) {}
