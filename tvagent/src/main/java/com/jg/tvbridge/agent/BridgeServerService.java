package com.jg.tvbridge.agent;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.IBinder;
import java.io.*;
import java.net.*;
import java.security.SecureRandom;
import java.util.Locale;
public class BridgeServerService extends Service {
 private volatile boolean running; private ServerSocket server; private SharedPreferences prefs;
 @Override public void onCreate(){super.onCreate();prefs=getSharedPreferences("bridge",MODE_PRIVATE);if(prefs.getString("auth_token",null)==null)prefs.edit().putString("auth_token",randomHex(32)).apply();if(prefs.getString("pair_secret",null)==null)prefs.edit().putString("pair_secret",randomHex(8)).apply();}
 @Override public int onStartCommand(Intent i,int f,int id){startServer();return START_STICKY;}
 private synchronized void startServer(){if(running)return;running=true;new Thread(()->{try{server=new ServerSocket();server.setReuseAddress(true);server.bind(new InetSocketAddress(8765));while(running&&!server.isClosed()){Socket s=server.accept();new Thread(()->handle(s)).start();}}catch(Exception ignored){}finally{running=false;}},"JGTVBridgeServer").start();}
 private void handle(Socket socket){try(Socket c=socket;BufferedReader in=new BufferedReader(new InputStreamReader(c.getInputStream(),"UTF-8"));OutputStream out=c.getOutputStream()){
 String first=in.readLine(),line,supplied="",bodyIn="";int length=0;
 while((line=in.readLine())!=null&&!line.isEmpty()){String low=line.toLowerCase(Locale.US);if(low.startsWith("x-jg-token:"))supplied=line.substring(line.indexOf(':')+1).trim();if(low.startsWith("content-length:"))length=Integer.parseInt(line.substring(line.indexOf(':')+1).trim());}
 if(length>0){char[] data=new char[length];int n=0;while(n<length){int r=in.read(data,n,length-n);if(r<0)break;n+=r;}bodyIn=new String(data,0,n);}
 int code=401;String response="{\"error\":\"unauthorized\"}";
 if("POST /pair HTTP/1.1".equals(first)){try{org.json.JSONObject j=new org.json.JSONObject(bodyIn);String expected=prefs.getString("pair_secret","");if(!expected.isEmpty()&&expected.equals(j.optString("pairSecret",""))){prefs.edit().putString("paired_device",j.optString("deviceName","Android")).remove("pair_secret").putBoolean("connect_requested",false).apply();code=200;response=new org.json.JSONObject().put("token",prefs.getString("auth_token","")).put("deviceId",prefs.getString("device_id","")).toString();}else{response="{\"error\":\"invalid_pair_code\"}";}}catch(Exception e){code=400;response="{\"error\":\"bad_request\"}";}}
 else if("GET /status HTTP/1.1".equals(first)&&supplied.equals(prefs.getString("auth_token",""))){code=200;response=new org.json.JSONObject().put("app","JG TV Bridge Agent").put("version","0.2.0").put("status","online").put("device",android.os.Build.MODEL).toString();}
 else if("GET /connect-request HTTP/1.1".equals(first)&&supplied.equals(prefs.getString("auth_token",""))){code=200;response=new org.json.JSONObject().put("connect",prefs.getBoolean("connect_requested",false)).toString();}
 else if("POST /connected HTTP/1.1".equals(first)&&supplied.equals(prefs.getString("auth_token",""))){prefs.edit().putBoolean("connect_requested",false).apply();code=200;response="{\"ok\":true}";}
 String reason=code==200?"OK":(code==400?"Bad Request":"Unauthorized");byte[] bytes=response.getBytes("UTF-8");String headers="HTTP/1.1 "+code+" "+reason+"\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: "+bytes.length+"\r\nConnection: close\r\n\r\n";out.write(headers.getBytes("UTF-8"));out.write(bytes);out.flush();
 }catch(Exception ignored){}}
 private String randomHex(int count){byte[] b=new byte[count];new SecureRandom().nextBytes(b);StringBuilder s=new StringBuilder();for(byte v:b)s.append(String.format(Locale.US,"%02x",v&255));return s.toString();}
 @Override public void onDestroy(){running=false;try{if(server!=null)server.close();}catch(Exception ignored){}super.onDestroy();}
 @Override public IBinder onBind(Intent i){return null;}
}