package com.crawler.fetch;
import java.net.URI;
public record FetchResponse(URI requestedUrl,URI finalUrl,int statusCode,String contentType,byte[] body,int retries,long durationMillis,String error,boolean securityBlocked){
 public boolean ok(){return error==null&&statusCode>=200&&statusCode<300&&body!=null;}
}
