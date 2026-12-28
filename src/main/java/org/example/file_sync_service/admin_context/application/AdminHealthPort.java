package org.example.file_sync_service.admin_context.application;
import java.util.List;
public interface AdminHealthPort {
 record Status(String name,boolean healthy,long ms){}
 List<Status> check();
}
