package com.jg.tvbridge.agent;
// Release rebuild for JG TV Bridge pointer accessibility and app icons.
import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.view.Gravity;
import android.widget.*;
import android.content.*;
import android.net.wifi.WifiManager;
import android.text.format.Formatter;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;
import java.net.*;
import java.util.*;
public class MainActivity extends Activity {
 private TextView info,recent,updateInfo; private ImageView qr; private SharedPreferences prefs;
 private Button updateButton;
 @Override public void onCreate(Bundle b){super.onCreate(b);prefs=getSharedPreferences("bridge",MODE_PRIVATE);
 if(prefs.getString("auth_token",null)==null)prefs.edit().putString("auth_token",randomHex(32)).apply();
 if(prefs.getString("device_id",null)==null)prefs.edit().putString("device_id",UUID.randomUUID().toString()).apply();
 if(prefs.getString("pair_secret",null)==null)prefs.edit().putString("pair_secret",randomHex(8)).apply();
 startService(new Intent(this,BridgeServerService.class));
 LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setGravity(Gravity.CENTER_HORIZONTAL);root.setPadding(28,22,28,22);root.setBackgroundColor(Color.rgb(12,18,32));
 TextView title=new TextView(this);title.setText("JG TV Bridge Agent");title.setTextSize(25);title.setTextColor(Color.WHITE);root.addView(title);
 TextView version=new TextView(this);version.setTextColor(0xFFB0BEC5);version.setText("Versión instalada: "+getInstalledVersion());root.addView(version);
 Button accessibility=new Button(this);accessibility.setText("Activar control remoto y puntero");root.addView(accessibility);accessibility.setOnClickListener(v->{try{startActivity(new Intent("android.settings.ACCESSIBILITY_SETTINGS"));}catch(Exception e){info.setText("No se pudieron abrir los ajustes de accesibilidad: "+e.getMessage());}});
 updateInfo=new TextView(this);updateInfo.setTextColor(Color.WHITE);updateInfo.setTextSize(15);updateInfo.setPadding(0,12,0,4);updateInfo.setText("Comprobando actualizaciones…");root.addView(updateInfo);
 updateButton=new Button(this);updateButton.setText("Buscar actualización");root.addView(updateButton);
 updateButton.setOnClickListener(v->TvAgentUpdater.check(this,updateInfo,updateButton));
 info=new TextView(this);info.setTextColor(Color.WHITE);info.setTextSize(16);info.setPadding(0,12,0,12);root.addView(info);
 qr=new ImageView(this);LinearLayout.LayoutParams qp=new LinearLayout.LayoutParams(420,420);qp.gravity=Gravity.CENTER;root.addView(qr,qp);
 Button newQr=new Button(this);newQr.setText("Generar QR de vinculación");root.addView(newQr);
 TextView rt=new TextView(this);rt.setText("DISPOSITIVOS RECIENTES");rt.setTextColor(Color.WHITE);rt.setTextSize(18);rt.setPadding(0,20,0,8);root.addView(rt);
 recent=new TextView(this);recent.setTextColor(Color.WHITE);recent.setTextSize(16);root.addView(recent);
 Button reconnect=new Button(this);reconnect.setText("Conectar dispositivo reciente");root.addView(reconnect);
 TextView foot=new TextView(this);foot.setTextColor(0xFFB0BEC5);foot.setText("Servidor local en puerto 8765. Se inicia al encender la TV. Ambos equipos deben usar la misma Wi-Fi.");root.addView(foot);
 NeonUi.apply(root);setContentView(root);newQr.setOnClickListener(v->generateQr());reconnect.setOnClickListener(v->requestReconnect());refreshRecent();generateQr();
 TvAgentUpdater.check(this,updateInfo,updateButton);
 }
 private String getInstalledVersion(){try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(Exception e){return "desconocida";}}
 private void generateQr(){String secret=randomHex(8);prefs.edit().putString("pair_secret",secret).apply();String ip=getIp();
 try{org.json.JSONObject j=new org.json.JSONObject().put("type","JGTVBRIDGE_PAIR").put("v",1).put("host",ip).put("port",8765).put("deviceId",prefs.getString("device_id","")).put("pairSecret",secret).put("deviceName",android.os.Build.MODEL);
 BitMatrix m=new MultiFormatWriter().encode(j.toString(),BarcodeFormat.QR_CODE,420,420);Bitmap b=Bitmap.createBitmap(420,420,Bitmap.Config.RGB_565);for(int x=0;x<420;x++)for(int y=0;y<420;y++)b.setPixel(x,y,m.get(x,y)?Color.BLACK:Color.WHITE);qr.setImageBitmap(b);
 info.setText("Servidor local: "+ip+":8765\nEscanea este QR desde JG TV Bridge en tu Redmi. El código se utiliza una sola vez.");}catch(Exception e){info.setText("No se pudo generar QR: "+e.getMessage());}}
 private void refreshRecent(){String n=prefs.getString("paired_device",null);recent.setText(n==null?"Todavía no hay dispositivos vinculados":"Último dispositivo: "+n+"\nVinculación permanente guardada");}
 private void requestReconnect(){if(prefs.getString("paired_device",null)==null){info.setText("Todavía no hay dispositivo reciente. Escanea primero el QR.");return;}prefs.edit().putBoolean("connect_requested",true).apply();info.setText("Esperando conexión de "+prefs.getString("paired_device","Redmi")+". El móvil debe estar encendido y tener JG TV Bridge disponible.");}
 private String getIp(){try{WifiManager w=(WifiManager)getApplicationContext().getSystemService(WIFI_SERVICE);String s=Formatter.formatIpAddress(w.getConnectionInfo().getIpAddress());if(!"0.0.0.0".equals(s))return s;}catch(Exception ignored){}
 try{for(Enumeration<NetworkInterface> e=NetworkInterface.getNetworkInterfaces();e.hasMoreElements();){NetworkInterface n=e.nextElement();for(Enumeration<InetAddress>a=n.getInetAddresses();a.hasMoreElements();){InetAddress x=a.nextElement();if(!x.isLoopbackAddress()&&x instanceof Inet4Address)return x.getHostAddress();}}}catch(Exception ignored){}return "0.0.0.0";}
 private String randomHex(int count){byte[]b=new java.security.SecureRandom().generateSeed(count);StringBuilder s=new StringBuilder();for(byte v:b)s.append(String.format(Locale.US,"%02x",v&255));return s.toString();}
}
