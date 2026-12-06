package dev.ron.locremote;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
final class Discovery {
 static List<String> scan()throws Exception{
  Set<String> ips=new LinkedHashSet<>();
  try(DatagramSocket sock=new DatagramSocket()){
   sock.setSoTimeout(350);
   String msg="M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: urn:dial-multiscreen-org:service:dial:1\r\n\r\n";
   byte[] b=msg.getBytes(StandardCharsets.US_ASCII);sock.send(new DatagramPacket(b,b.length,InetAddress.getByName("239.255.255.250"),1900));
   long end=System.nanoTime()+3500000000L;
   while(System.nanoTime()<end){try{byte[] buf=new byte[8192];DatagramPacket p=new DatagramPacket(buf,buf.length);sock.receive(p);String reply=new String(p.getData(),0,p.getLength(),StandardCharsets.UTF_8);if(p.getAddress().isSiteLocalAddress()&&reply.startsWith("HTTP/1.1 200")){String h=p.getAddress().getHostAddress();if(h!=null&&!h.contains(":"))ips.add(h);}}catch(SocketTimeoutException ignored){}}
  }
  List<String> found=new ArrayList<>();
  for(String ip:ips){try{HttpURLConnection c=(HttpURLConnection)new URL("http://"+ip+":8009/apps/FireTVRemote").openConnection();try{c.setInstanceFollowRedirects(false);c.setConnectTimeout(700);c.setReadTimeout(700);if(c.getResponseCode()==200)found.add(ip);}finally{c.disconnect();}}catch(IOException ignored){}}
  return found;
 }
}
