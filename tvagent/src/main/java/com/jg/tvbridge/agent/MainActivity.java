package com.jg.tvbridge.agent;
import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.view.Gravity;
import android.widget.*;
import java.net.*;
import java.io.*;
import java.security.SecureRandom;
import java.util.Collections;

public class MainActivity extends Activity {
 private ServerSocket server;
 private Thread worker;
 private String token;
 private TextView info;
 @Override public void onCreate(Bundle b) {
  super.onCreate(b);
  LinearLayout root=new LinearLayout(this); root.setOrientation(1); root.setGravity(Gravity.CENTER_VERTICAL); root.setPadding(30,30,30,30); root.setBackgroundColor(Color.rgb(12,18,32));
  TextView title=new TextView(this); title.setText("JG TV Bridge Agent"); title.setTextSize(26); title.setTextColor(Color.WHITE); root.addView(title);
  info=new TextView(this); info.setTextColor(Color.WHITE); info.setText("Servidor detenido."); root.addView(info);
  Button start=new Button(this); start.setText("Iniciar servidor local"); root.addView(start);
  Button stop=new Button(this); stop.setText("Detener servidor"); root.addView(stop);
  setContentView(root);
  start.setOnClickListener(v->startServer()); stop.setOnClickListener(v->stopServer());
 }
 private void startServer() {
  if(worker!=null&&worker.isAlive())return;
  try {
   byte[] b=new byte[24]; new SecureRandom().nextBytes(b); StringBuilder s=new StringBuilder();
   for(byte x:b)s.append(String.format(java.util.Locale.US,"%02x",x&255)); token=s.toString();
   server=new ServerSocket(); server.setReuseAddress(true); server.bind(new InetSocketAddress(8765));
   worker=new Thread(()->{
    while(!server.isClosed())try{Socket client=server.accept(); handle(client);}catch(IOException e){if(!server.isClosed())e.printStackTrace();}
   }); worker.start();
   info.setText("Servidor activo en puerto 8765\nToken: "+token+"\nBusca la IP de red del televisor en Ajustes.");
  }catch(Exception e){info.setText("Error al iniciar: "+e.getMessage());}
 }
 private void handle(Socket socket) {
  new Thread(()->{
   try(Socket c=socket; BufferedReader in=new BufferedReader(new InputStreamReader(c.getInputStream())); OutputStream out=c.getOutputStream()){
    String first=in.readLine(); String supplied=""; String line;
    while((line=in.readLine())!=null&&!line.isEmpty())if(line.toLowerCase(java.util.Locale.US).startsWith("x-jg-token:"))supplied=line.substring(line.indexOf(':')+1).trim();
    boolean ok="GET /status HTTP/1.1".equals(first)&&token.equals(supplied);
    String body=ok?"{\"app\":\"JG TV Bridge Agent\",\"version\":\"0.1.0\",\"status\":\"online\"}":"{\"error\":\"unauthorized_or_not_found\"}";
    byte[] data=body.getBytes("UTF-8"); String head="HTTP/1.1 "+(ok?"200 OK":"401 Unauthorized")+"\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: "+data.length+"\r\nConnection: close\r\n\r\n";
    out.write(head.getBytes("UTF-8")); out.write(data); out.flush();
   }catch(Exception ignored){}
  }).start();
 }
 private void stopServer() {
  try{if(server!=null)server.close();}catch(IOException ignored){}
  worker=null; info.setText("Servidor detenido.");
 }
 @Override protected void onDestroy(){stopServer();super.onDestroy();}
}
