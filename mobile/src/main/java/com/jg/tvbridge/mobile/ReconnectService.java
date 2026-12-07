package com.jg.tvbridge.mobile;
import android.app.*;
import android.content.*;
import android.os.*;
import android.graphics.Color;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
public class ReconnectService extends Service {
 private static final String CHANNEL="jg_bridge_connection";
 private final Handler handler=new Handler(Looper.getMainLooper());
 private volatile boolean active;
 private Runnable poller;
 @Override public void onCreate(){super.onCreate();createChannel();startForeground(7,notification("Esperando la TV vinculada"));active=true;poller=new Runnable(){public void run(){if(!active)return;new Thread(()->checkTv()).start();handler.postDelayed(this,20000);}};handler.post(poller);}
 @Override public int onStartCommand(Intent i,int f,int id){return START_STICKY;}
 private void checkTv(){
  SharedPreferences p=getSharedPreferences("paired_tv",MODE_PRIVATE);String host=p.getString("host",""),token=p.getString("token","");int port=p.getInt("port",8765);
  if(host.isEmpty()||token.isEmpty()){update("Vincula una TV para activar la reconexión");return;}
  HttpURLConnection c=null;
  try{
   URL request=new URL("http://"+host+":"+port+"/connect-request");c=(HttpURLConnection)request.openConnection();c.setConnectTimeout(4000);c.setReadTimeout(4000);c.setRequestProperty("X-JG-Token",token);int rc=c.getResponseCode();boolean requested=false;
   if(rc==200){BufferedReader r=new BufferedReader(new InputStreamReader(c.getInputStream(),"UTF-8"));StringBuilder b=new StringBuilder();String l;while((l=r.readLine())!=null)b.append(l);r.close();requested=new JSONObject(b.toString()).optBoolean("connect",false);}
   c.disconnect();c=null;
   URL status=new URL("http://"+host+":"+port+"/status");c=(HttpURLConnection)status.openConnection();c.setConnectTimeout(4000);c.setReadTimeout(4000);c.setRequestProperty("X-JG-Token",token);int code=c.getResponseCode();
   if(code==200){update("Conectada con "+p.getString("tv_name","la TV"));if(requested)sendConnected(host,port,token);}
   else update("TV encontrada; verificando vinculación");
  }catch(Exception e){update("Buscando TV vinculada…");}
  finally{if(c!=null)c.disconnect();}
 }
 private void sendConnected(String h,int p,String token){HttpURLConnection c=null;try{c=(HttpURLConnection)new URL("http://"+h+":"+p+"/connected").openConnection();c.setRequestMethod("POST");c.setDoOutput(true);c.setConnectTimeout(3000);c.setReadTimeout(3000);c.setRequestProperty("X-JG-Token",token);c.setFixedLengthStreamingMode(0);c.getOutputStream().close();c.getResponseCode();}catch(Exception ignored){}finally{if(c!=null)c.disconnect();}}
 private void createChannel(){if(Build.VERSION.SDK_INT>=26){NotificationChannel ch=new NotificationChannel(CHANNEL,"JG TV Bridge",NotificationManager.IMPORTANCE_LOW);ch.setDescription("Estado de reconexión con el televisor");((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(ch);}}
 private Notification notification(String s){if(Build.VERSION.SDK_INT>=26)return new Notification.Builder(this,CHANNEL).setContentTitle("JG TV Bridge").setContentText(s).setSmallIcon(android.R.drawable.stat_sys_data_bluetooth).setOngoing(true).build();return new Notification.Builder(this).setContentTitle("JG TV Bridge").setContentText(s).setSmallIcon(android.R.drawable.stat_sys_data_bluetooth).setOngoing(true).build();}
 private void update(String s){handler.post(()->{if(active)((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).notify(7,notification(s));});}
 @Override public void onDestroy(){active=false;handler.removeCallbacksAndMessages(null);super.onDestroy();}
 @Override public IBinder onBind(Intent i){return null;}
}