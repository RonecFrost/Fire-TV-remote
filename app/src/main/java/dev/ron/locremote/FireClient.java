package dev.ron.locremote;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.*;
import javax.net.ssl.*;
import org.json.JSONObject;
final class FireClient {
 final String ip;
 String token,fingerprint;
 FireClient(String ip,String token,String fingerprint)throws Exception {
  if(!ip.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}"))throw new IOException("Enter a local IPv4 address");
  InetAddress a=InetAddress.getByName(ip);
  if(!a.isSiteLocalAddress())throw new IOException("Only private LAN addresses supported");
  this.ip=a.getHostAddress();this.token=token;this.fingerprint=fingerprint;
 }
 static JSONObject body(String k,String v)throws Exception{return new JSONObject().put(k,v);}
 static String fingerprint(X509Certificate c)throws CertificateException {
  try{byte[] h=MessageDigest.getInstance("SHA-256").digest(c.getEncoded());StringBuilder b=new StringBuilder();for(byte v:h)b.append(String.format(java.util.Locale.ROOT,"%02x",v&255));return b.toString();}catch(GeneralSecurityException e){throw new CertificateException(e);}
 }
 SSLSocketFactory tls(boolean pair)throws Exception {
  SSLContext ctx=SSLContext.getInstance("TLS");
  ctx.init(null,new TrustManager[]{new X509TrustManager(){
   public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}
   public void checkClientTrusted(X509Certificate[] c,String a)throws CertificateException{throw new CertificateException("Unexpected client certificate");}
   public void checkServerTrusted(X509Certificate[] c,String a)throws CertificateException{
    if(c==null||c.length==0)throw new CertificateException("No TV certificate");
    String got=FireClient.fingerprint(c[0]);
    if(fingerprint==null||fingerprint.isEmpty()){if(!pair)throw new CertificateException("Pair with TV first");fingerprint=got;}
    else if(!fingerprint.equals(got))throw new CertificateException("TV certificate changed; re-pair explicitly");
   }
  }},new SecureRandom());return ctx.getSocketFactory();
 }
 static final class HttpError extends IOException{final int code;HttpError(int c){super("TV replied HTTP "+c);code=c;}}
 String request(String method,String path,JSONObject body,boolean pair)throws Exception{
  HttpsURLConnection c=(HttpsURLConnection)new URL("https://"+ip+":8080"+path).openConnection();
  try{
   c.setSSLSocketFactory(tls(pair));c.setHostnameVerifier((h,s)->ip.equals(h));c.setInstanceFollowRedirects(false);c.setConnectTimeout(2200);c.setReadTimeout(2500);c.setRequestMethod(method);
   c.setRequestProperty("X-Api-Key","0987654321");c.setRequestProperty("Content-Type","application/json; charset=utf-8");
   if(!pair&&token!=null&&!token.isEmpty())c.setRequestProperty("X-Client-Token",token);
   if(method.equals("POST")){byte[] b=body==null?new byte[0]:body.toString().getBytes(StandardCharsets.UTF_8);c.setDoOutput(true);c.setFixedLengthStreamingMode(b.length);try(OutputStream o=c.getOutputStream()){o.write(b);}}
   int code=c.getResponseCode();if(code<200||code>=300)throw new HttpError(code);
   try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(out.size()+n>1048576)throw new IOException("Response too large");out.write(b,0,n);}return out.toString("UTF-8");}
  }finally{c.disconnect();}
 }
 void wake()throws Exception{
  HttpURLConnection c=(HttpURLConnection)new URL("http://"+ip+":8009/apps/FireTVRemote").openConnection();
  try{c.setInstanceFollowRedirects(false);c.setConnectTimeout(2200);c.setReadTimeout(2200);c.setRequestMethod("POST");c.setDoOutput(true);c.setFixedLengthStreamingMode(0);try(OutputStream out=c.getOutputStream()){}int code=c.getResponseCode();if(code<200||code>=300)throw new HttpError(code);}finally{c.disconnect();}
 }
 void startPair()throws Exception{try{wake();}catch(IOException ignored){}request("POST","/v1/FireTV/pin/display",body("friendlyName","Local Fire Remote"),true);}
 void verify(String pin)throws Exception{if(!pin.matches("[0-9]{4}"))throw new IOException("Enter four digits");String r=request("POST","/v1/FireTV/pin/verify",body("pin",pin),true);token=new JSONObject(r).optString("description","");if(token.isEmpty())throw new IOException("PIN rejected");status();}
 void status()throws Exception{request("GET","/v1/FireTV/status",null,false);}
 void key(String key)throws Exception{request("POST","/v1/FireTV?action="+key,null,false);}
 void play()throws Exception{request("POST","/v1/media?action=play",null,false);}
 void scan(String d)throws Exception{request("POST","/v1/media?action=scan",new JSONObject().put("direction",d).put("durationInSeconds","10").put("speed","1"),false);}
 void text(String t)throws Exception{try{request("POST","/v1/FireTV/keyboard",body("text",t),false);}catch(HttpError e){if(e.code!=400&&e.code!=404&&e.code!=405)throw e;request("POST","/v1/FireTV/text",body("text",t),false);}}
 void launch(String p)throws Exception{if(!p.matches("[a-zA-Z0-9_.]+"))throw new IOException("Invalid package");request("POST","/v1/FireTV/app/"+p,null,false);}
}
