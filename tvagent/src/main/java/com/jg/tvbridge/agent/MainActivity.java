package com.jg.tvbridge.agent;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.view.Gravity;
import android.widget.*;

import java.net.*;
import java.io.*;
import java.security.SecureRandom;
import java.util.Locale;

public class MainActivity extends Activity {
 private ServerSocket server;
 private Thread worker;
 private String token;
 private TextView info;

 private final Object authLock = new Object();
 private int failedAttempts = 0;
 private long blockedUntil = 0L;
 private static final int MAX_ATTEMPTS = 5;
 private static final long LOCKOUT_MS = 30_000L;

 @Override public void onCreate(Bundle b) {
  super.onCreate(b);
  LinearLayout root=new LinearLayout(this);
  root.setOrientation(1);
  root.setGravity(Gravity.CENTER_VERTICAL);
  root.setPadding(30,30,30,30);
  root.setBackgroundColor(Color.rgb(12,18,32));

  TextView title=new TextView(this);
  title.setText("JG TV Bridge Agent");
  title.setTextSize(26);
  title.setTextColor(Color.WHITE);
  root.addView(title);

  info=new TextView(this);
  info.setTextColor(Color.WHITE);
  info.setText("Servidor detenido.");
  root.addView(info);

  Button start=new Button(this);
  start.setText("Iniciar servidor local");
  root.addView(start);

  Button stop=new Button(this);
  stop.setText("Detener servidor");
  root.addView(stop);

  setContentView(root);
  start.setOnClickListener(v->startServer());
  stop.setOnClickListener(v->stopServer());
 }

 private void startServer() {
  if(worker!=null&&worker.isAlive())return;
  try {
   int pin=new SecureRandom().nextInt(10000);
   token=String.format(Locale.US,"%04d",pin);

   synchronized(authLock) {
    failedAttempts=0;
    blockedUntil=0L;
   }

   server=new ServerSocket();
   server.setReuseAddress(true);
   server.bind(new InetSocketAddress(8765));

   worker=new Thread(()->{
    while(!server.isClosed()) {
     try {
      Socket client=server.accept();
      client.setSoTimeout(5000);
      handle(client);
     } catch(IOException e) {
      if(!server.isClosed())e.printStackTrace();
     }
    }
   });
   worker.start();

   info.setText("Servidor activo en puerto 8765\nPIN: "+token+
    "\nPIN numérico de 4 dígitos. Se genera uno nuevo cada vez que inicias el servidor.\n"+
    "Tras 5 PIN incorrectos se bloquean los intentos durante 30 segundos.\n"+
    "Busca la IP de red del televisor en Ajustes.");
  } catch(Exception e) {
   info.setText("Error al iniciar: "+e.getMessage());
  }
 }

 private void handle(Socket socket) {
  new Thread(()->{
   try(Socket c=socket;
       BufferedReader in=new BufferedReader(new InputStreamReader(c.getInputStream(),"UTF-8"));
       OutputStream out=c.getOutputStream()) {

    String first=in.readLine();
    String supplied="";
    String line;
    while((line=in.readLine())!=null&&!line.isEmpty()) {
     if(line.toLowerCase(Locale.US).startsWith("x-jg-token:")) {
      supplied=line.substring(line.indexOf(':')+1).trim();
     }
    }

    int status;
    String body;
    synchronized(authLock) {
     long now=System.currentTimeMillis();
     if(now<blockedUntil) {
      status=429;
      body="{\"error\":\"too_many_attempts\",\"retry_after_seconds\":30}";
     } else if("GET /status HTTP/1.1".equals(first)&&token!=null&&token.equals(supplied)) {
      failedAttempts=0;
      status=200;
      body="{\"app\":\"JG TV Bridge Agent\",\"version\":\"0.1.0\",\"status\":\"online\"}";
     } else {
      failedAttempts++;
      if(failedAttempts>=MAX_ATTEMPTS) {
       blockedUntil=now+LOCKOUT_MS;
       failedAttempts=0;
      }
      status=401;
      body="{\"error\":\"unauthorized_or_not_found\"}";
     }
    }

    String reason=status==200?"OK":(status==429?"Too Many Requests":"Unauthorized");
    byte[] data=body.getBytes("UTF-8");
    String head="HTTP/1.1 "+status+" "+reason+
     "\r\nContent-Type: application/json; charset=utf-8"+
     "\r\nContent-Length: "+data.length+
     "\r\nConnection: close\r\n\r\n";
    out.write(head.getBytes("UTF-8"));
    out.write(data);
    out.flush();
   } catch(Exception ignored) {}
  }).start();
 }

 private void stopServer() {
  try {
   if(server!=null)server.close();
  } catch(IOException ignored) {}
  server=null;
  worker=null;
  token=null;
  synchronized(authLock) {
   failedAttempts=0;
   blockedUntil=0L;
  }
  if(info!=null)info.setText("Servidor detenido.");
 }

 @Override protected void onDestroy() {
  stopServer();
  super.onDestroy();
 }
}
