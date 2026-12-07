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
 private SSLSocketFactory pairingTls, commandTls;
 private long lastRecoveryNanos=0;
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
  if(pair && pairingTls!=null)return pairingTls;
  if(!pair && commandTls!=null)return commandTls;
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
  }},new SecureRandom());SSLSocketFactory factory=ctx.getSocketFactory();if(pair)pairingTls=factory;else commandTls=factory;return factory;
 }
 static final class HttpError extends IOException{final int code;HttpError(int c){super("TV replied HTTP "+c);code=c;}}
 static final class BeforeSend extends IOException{
  BeforeSend(String path,IOException cause){super(path+": could not connect to TV ("+cause.getMessage()+")",cause);}
 }
 String request(String method,String path,JSONObject body,boolean pair)throws Exception{
  try{return requestOnce(method,path,body,pair);}
  catch(BeforeSend first){
   if(pair)throw first;
   long now=System.nanoTime();
   if(lastRecoveryNanos!=0&&now-lastRecoveryNanos<5000000000L)throw first;
   lastRecoveryNanos=now;
   try{activateRemote();}catch(Exception wakeError){first.addSuppressed(wakeError);throw new IOException("TV remote service unavailable — check TV Wi-Fi or use Devices to rediscover",first);}
   // Only retry a proven pre-send connection failure. Never replay a read timeout.
   return requestOnce(method,path,body,false);
  }
 }
 String requestOnce(String method,String path,JSONObject body,boolean pair)throws Exception{
  HttpsURLConnection c=(HttpsURLConnection)new URL("https://"+ip+":8080"+path).openConnection();
  try{
   c.setSSLSocketFactory(tls(pair));c.setHostnameVerifier((h,s)->ip.equals(h));c.setInstanceFollowRedirects(false);c.setConnectTimeout(pair?5000:3000);c.setReadTimeout(pair?15000:6000);c.setRequestMethod(method);
   c.setRequestProperty("Connection","close");c.setRequestProperty("User-Agent","okhttp/4.10.0");c.setRequestProperty("X-Api-Key","0987654321");c.setRequestProperty("Content-Type","application/json; charset=utf-8");
   if(!pair&&token!=null&&!token.isEmpty())c.setRequestProperty("X-Client-Token",token);
   byte[] payload=null;
   if(method.equals("POST")){payload=body==null?new byte[0]:body.toString().getBytes(StandardCharsets.UTF_8);c.setDoOutput(true);c.setFixedLengthStreamingMode(payload.length);}
   // Establish the TCP/TLS connection before writing any command bytes.
   try{c.connect();}
   catch(ConnectException e){throw new BeforeSend(path,e);}
   catch(SocketTimeoutException e){
    String detail=String.valueOf(e.getMessage()).toLowerCase(java.util.Locale.ROOT);
    if(detail.contains("connect")&&!detail.contains("read"))throw new BeforeSend(path,e);
    throw e;
   }
   if(payload!=null){try(OutputStream o=c.getOutputStream()){o.write(payload);}}
   int code=c.getResponseCode();if(code<200||code>=300)throw new HttpError(code);
   if(!path.endsWith("/pin/verify")&&!method.equals("GET"))return "";
   try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
    byte[] b=new byte[1024];int n;
    while((n=in.read(b))!=-1){
     if(out.size()+n>65536)throw new IOException("TV response too large");
     out.write(b,0,n);
     String partial=out.toString("UTF-8").trim();
     if(partial.endsWith("}")){try{new JSONObject(partial);return partial;}catch(org.json.JSONException ignored){}}
    }
    return out.toString("UTF-8");
   }
  }catch(SocketTimeoutException e){throw new IOException(path+": response timed out; command may already have been received",e);}
  catch(ConnectException e){throw new IOException(path+": connection lost; delivery not confirmed",e);}
  finally{c.disconnect();}
 }
 void wake()throws Exception{
  HttpURLConnection c=(HttpURLConnection)new URL("http://"+ip+":8009/apps/FireTVRemote").openConnection();
  try{c.setInstanceFollowRedirects(false);c.setConnectTimeout(2200);c.setReadTimeout(2200);c.setRequestMethod("POST");c.setDoOutput(true);c.setFixedLengthStreamingMode(0);try(OutputStream out=c.getOutputStream()){}int code=c.getResponseCode();if(code<200||code>=300)throw new HttpError(code);}finally{c.disconnect();}
 }
 void activateRemote()throws Exception{
  Exception dialError=null;
  try{wake();}catch(Exception e){dialError=e;}
  long deadline=System.nanoTime()+6500000000L;
  IOException last=null;
  do{
   try(Socket probe=new Socket()){
    probe.connect(new InetSocketAddress(ip,8080),650);
    return;
   }catch(IOException e){last=e;}
   Thread.sleep(300);
  }while(System.nanoTime()<deadline);
  IOException error=new IOException("Fire TV remote service did not start",last);
  if(dialError!=null)error.addSuppressed(dialError);
  throw error;
 }
 void startPair()throws Exception{try{activateRemote();}catch(IOException ignored){}request("POST","/v1/FireTV/pin/display",body("friendlyName","Local Fire Remote"),true);}
 void verify(String pin)throws Exception{if(!pin.matches("[0-9]{4}"))throw new IOException("Enter four digits");String r=request("POST","/v1/FireTV/pin/verify",body("pin",pin),true);if(r.trim().isEmpty())throw new IOException("PIN verification returned no token; request a fresh PIN");token=new JSONObject(r).optString("description","").trim();if(token.isEmpty())throw new IOException("PIN rejected — request a new PIN");}
 void status()throws Exception{request("GET","/v1/FireTV/status",null,false);}
 void reconnect()throws Exception{lastRecoveryNanos=0;status();}
 void key(String key)throws Exception{request("POST","/v1/FireTV?action="+key,null,false);}
 void keyAction(String key,String action)throws Exception{
  request("POST","/v1/FireTV?action="+key,body("keyActionType",action),false);
 }
 void volumeKey(String action)throws Exception{
  if(!action.equals("volume_down")&&!action.equals("volume_up")&&!action.equals("mute"))throw new IOException("Unknown volume action");
  try{key(action);}catch(HttpError e){
   if(e.code==400||e.code==404||e.code==405||e.code==501)throw new IOException("Wi-Fi volume command unsupported (HTTP "+e.code+"). Check Equipment Control or audio output.");
   throw e;
  }
 }
 void homeLauncher()throws Exception{launch("com.amazon.tv.launcher");}
 String deviceInfo()throws Exception{
  JSONObject info=new JSONObject(request("GET","/v1/FireTV/status",null,false));
  return "Fire OS: "+info.optString("osVersion","unknown")+"\nPlatform: "+info.optString("platformType","unknown")+"\nRemote service: "+info.optString("turnstileVersion","unknown");
 }
 void homePress(int holdMs)throws Exception{
  Exception failure=null;
  try{keyAction("home","keyDown");Thread.sleep(Math.max(100,Math.min(1500,holdMs)));}
  catch(Exception ex){failure=ex;}
  finally{
   try{keyAction("home","keyUp");}
   catch(Exception ex){if(failure==null)failure=ex;else failure.addSuppressed(ex);}
  }
  if(failure!=null)throw failure;
 }
 void direction(String key,int holdMs)throws Exception{
  if(!key.matches("dpad_(up|down|left|right)"))throw new IOException("Invalid direction");
  if(holdMs==0){key(key);return;}
  // Always attempt key-up even if the down response is lost.
  Exception failure=null;
  try{keyAction(key,"keyDown");Thread.sleep(Math.max(25,Math.min(holdMs,675)));}
  catch(Exception ex){failure=ex;}
  finally{
   try{keyAction(key,"keyUp");}
   catch(Exception release){if(failure==null)failure=release;else failure.addSuppressed(release);}
  }
  if(failure!=null)throw failure;
 }
 void play()throws Exception{request("POST","/v1/media?action=play",null,false);}
 void scan(String d)throws Exception{request("POST","/v1/media?action=scan",new JSONObject().put("direction",d).put("durationInSeconds","10").put("speed","1"),false);}
 static final class KeyboardState {
  final String state,mode,text;
  KeyboardState(String state,String mode,String text){this.state=state;this.mode=mode;this.text=text;}
  boolean active(){return "visible".equalsIgnoreCase(state)||"text".equalsIgnoreCase(state);}
  boolean readable(){return active()&&text!=null&&!mode.toLowerCase(java.util.Locale.ROOT).matches(".*(password|pin|secret|secure).*");}
  String summary(){return "State: "+state+" / Mode: "+mode;}
 }
 KeyboardState keyboardState()throws Exception{
  String raw=request("GET","/v1/FireTV/keyboard",null,false);
  JSONObject data;
  try{data=new JSONObject(raw);}catch(org.json.JSONException bad){throw new IOException("TV returned an unrecognized keyboard-state response");}
  // Text is used transiently for explicit live synchronization; never log it.
  String state=data.optString("state","unknown");
  String mode=data.isNull("mode")?"none":data.optString("mode","unknown");
  if(!state.matches("[a-zA-Z0-9_-]{1,40}"))state="unknown";
  if(!mode.matches("[a-zA-Z0-9_-]{1,40}"))mode="unknown";
  return new KeyboardState(state,mode,data.isNull("text")?null:data.optString("text",null));
 }
 void replaceVerified(String previous,String next)throws Exception{
  KeyboardState before=keyboardState();
  if(!before.readable())throw new IOException("TV field cannot be verified; use manual Send");
  if(!before.text.equals(previous))throw new IOException("TV field changed; turn Live on again to resync");
  if(previous.equals(next))return;
  request("POST","/v1/FireTV/keyboard",body("text",next),false);
  KeyboardState after=keyboardState();
  if(after.readable()&&!next.equals(after.text)&&previous.equals(after.text)){
   Thread.sleep(180);after=keyboardState();
  }
  if(!after.readable()||!next.equals(after.text))throw new IOException("TV did not confirm replacement; live typing stopped. Check the TV field");
 }
 String checkedText(String t)throws Exception{
  boolean checked=true;
  try{
   KeyboardState state=keyboardState();
   if(!state.active())return "TV keyboard not exposed to remote input. "+state.summary()+". Try Legacy or test Fire TV home search.";
  }catch(HttpError e){if(e.code!=400&&e.code!=404&&e.code!=405&&e.code!=501)throw e;checked=false;}
  try{request("POST","/v1/FireTV/keyboard",body("text",t),false);return "Modern text accepted"+(checked?"":" (keyboard state unavailable)")+". Check the TV for visible text.";}
  catch(HttpError e){if(e.code!=400&&e.code!=404&&e.code!=405&&e.code!=501)throw e;legacyText(t);return "Legacy text accepted. Check the TV for visible text.";}
 }
 void legacyText(String t)throws Exception{request("POST","/v1/FireTV/text",body("text",t),false);}
 void launch(String p)throws Exception{if(!p.matches("[a-zA-Z0-9_.]+"))throw new IOException("Invalid package");request("POST","/v1/FireTV/app/"+p,null,false);}
}
