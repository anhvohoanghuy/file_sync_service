package org.example.file_sync_service.file_context.domain.model.valueobject;
import java.util.Arrays;
public record RelativeFilePath(String value) {
 public RelativeFilePath {
  if(value==null||value.isBlank()||value.length()>1024||value.startsWith("/")||value.contains("\\")||value.contains(":"))throw new IllegalArgumentException("Invalid relative file path");
  if(Arrays.stream(value.split("/",-1)).anyMatch(s->s.isBlank()||s.equals(".")||s.equals("..")||s.chars().anyMatch(Character::isISOControl)))throw new IllegalArgumentException("Invalid path segment");
 }
 public static RelativeFilePath of(String directory,String fileName){
  if(fileName==null||fileName.isBlank()||fileName.contains("/")||fileName.contains("\\"))throw new IllegalArgumentException("Invalid file name");
  String dir=directory==null?"":directory.replace('\\','/').replaceAll("/+$","");
  if(directory!=null&&(directory.startsWith("/")||directory.startsWith("\\")))throw new IllegalArgumentException("Absolute paths are not allowed");
  return new RelativeFilePath(dir.isBlank()?fileName:dir+"/"+fileName);
 }
 public RelativeFilePath withSuffix(int n){
  if(n<1)throw new IllegalArgumentException("Suffix must be positive");int slash=value.lastIndexOf('/');String dir=slash<0?"":value.substring(0,slash+1);String name=value.substring(slash+1);int dot=name.lastIndexOf('.');return new RelativeFilePath(dir+(dot>0?name.substring(0,dot)+" ("+n+")"+name.substring(dot):name+" ("+n+")"));
 }
}
