package com.jg.tvbridge.agent;
// Release rebuild for JG TV Bridge pointer accessibility and app icons.
import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.view.Gravity;
import android.widget.*;
import android.content.*;
import android.provider.Settings;
import android.content.ComponentName;
import android.text.TextUtils;
import android.net.wifi.WifiManager;
import android.text.format.Formatter;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;
import java.net.*;
import java.util.*;

public class MainActivity extends Activity {
 private TextView info,recent,updateInfo,accessibilityStatus;
 private ImageView qr;
 private SharedPreferences prefs;
 private Button updateButton;

 @Override public void onCreate(Bundle b){
  super.onCreate(b);
  prefs=getSharedPreferences("bridge",MODE_PRIVATE);
  if(prefs.getString("auth_token",null)==null)prefs.edit().putString("auth_token",randomHex(32)).apply();
  if(prefs.getString("device_id",null)==null)prefs.edit().putString("device_id",UUID.randomUUID().toString()).apply();
  if(prefs.getString("pair_secret",null)==null)prefs.edit().putString("pair_secret",randomHex(8)).apply();
  startService(new Intent(this,BridgeServerService.class));

  LinearLayout root=new LinearLayout(this);
  root.setOrientation(1);
  root.setGravity(Gravity.CENTER_HORIZONTAL);
  root.setPadding(28,22,28,22);
  root.setBackgroundColor(Color.rgb(12,18,32));

  TextView title=new TextView(this);
  title.setText("JG TV Bridge Agent");
  title.setTextSize(25);
  title.setTextColor(Color.WHITE);
  root.addView(title);

  TextView version=new TextView(this);
  version.setTextColor(0xFFB0BEC5);
  version.setText("Versión instalada: "+getInstalledVersion());
  root.addView(version);

  TextView accessibilityTitle=new TextView(this);
  accessibilityTitle.setTextColor(Color.WHITE);
  accessibilityTitle.setTextSize(17);
  accessibilityTitle.setPadding(0,16,0,4);
  accessibilityTitle.setText("PERMISO DEL PUNTERO");
  root.addView(accessibilityTitle);

  accessibilityStatus=new TextView(this);
  accessibilityStatus.setTextColor(0xFFFFD180);
  accessibilityStatus.setTextSize(14);
  accessibilityStatus.setPadding(0,4,0,8);
  root.addView(accessibilityStatus);

  TextView accessibilityHelp=new TextView(this);
  accessibilityHelp.setTextColor(0xFFB0BEC5);
  accessibilityHelp.setTextSize(13);
  accessibilityHelp.setText("Para mostrar la flecha sobre otras aplicaciones, Android debe permitir activar el servicio de accesibilidad de JG TV Bridge Agent. La autorización se confirma manualmente en los ajustes del televisor.");
  root.addView(accessibilityHelp);

  Button accessibility=new Button(this);
  accessibility.setText("Solicitar activación del puntero");
  root.addView(accessibility);
  accessibility.setOnClickListener(v->openAccessibilitySettings());

  updateInfo=new TextView(this);
  updateInfo.setTextColor(Color.WHITE);
  updateInfo.setTextSize(15);
  updateInfo.setPadding(0,12,0,4);
  updateInfo.setText("Comprobando actualizaciones…");
  root.addView(updateInfo);

  updateButton=new Button(this);
  updateButton.setText("Buscar actualización");
  root.addView(updateButton);
  updateButton.setOnClickListener(v->TvAgentUpdater.check(this,updateInfo,updateButton));

  info=new TextView(this);
  info.setTextColor(Color.WHITE);
  info.setTextSize(16);
  info.setPadding(0,12,0,12);
  root.addView(info);

  qr=new ImageView(this);
  LinearLayout.LayoutParams qp=new LinearLayout.LayoutParams(420,420);
  qp.gravity=Gravity.CENTER;
  root.addView(qr,qp);

  Button newQr=new Button(this);
  newQr.setText("Generar QR de vinculación");
  root.addView(newQr);

  TextView rt=new TextView(this);
  rt.setText("DISPOSITIVOS RECIENTES");
  rt.setTextColor(Color.WHITE);
  rt.setTextSize(18);
  rt.setPadding(0,20,0,8);
  root.addView(rt);

  recent=new TextView(this);
  recent.setTextColor(Color.WHITE);
  recent.setTextSize(16);
  root.addView(recent);

  Button reconnect=new Button(this);
  reconnect.setText("Conectar dispositivo reciente");
  root.addView(reconnect);

  TextView foot=new TextView(this);
  foot.setTextColor(0xFFB0BEC5);
  foot.setText("Servidor local en puerto 8765. Se inicia al encender la TV. Ambos equipos deben usar la misma Wi-Fi.");
  root.addView(foot);

  NeonUi.apply(root);
  setContentView(root);
  newQr.setOnClickListener(v->generateQr());
  reconnect.setOnClickListener(v->requestReconnect());
  refreshRecent();
  refreshAccessibilityStatus();
  generateQr();
  TvAgentUpdater.check(this,updateInfo,updateButton);
 }

 @Override protected void onResume(){
  super.onResume();
  refreshAccessibilityStatus();
 }

 private void openAccessibilitySettings(){
  try{
   Intent intent=new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
   if(intent.resolveActivity(getPackageManager())!=null){
    startActivity(intent);
    return;
   }
  }catch(Exception ignored){}

  try{
   Intent fallback=new Intent(Settings.ACTION_SETTINGS);
   if(fallback.resolveActivity(getPackageManager())!=null){
    startActivity(fallback);
    if(info!=null)info.setText("Este televisor no ofrece una pantalla de accesibilidad directamente. Revisa en Ajustes si existe la opción Accesibilidad. Si no aparece, el firmware puede no incluir el menú necesario para activar el puntero.");
    return;
   }
  }catch(Exception ignored){}

  if(info!=null)info.setText("No se pudieron abrir los ajustes del televisor. El permiso debe activarse manualmente desde Android; la aplicación no puede concedérselo por sí sola.");
 }

 private boolean isPointerAccessibilityEnabled(){
  try{
   String enabled=Settings.Secure.getString(getContentResolver(),Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
   if(enabled==null)return false;
   String expected=new ComponentName(this,RemoteAccessibilityService.class).flattenToString();
   TextUtils.SimpleStringSplitter splitter=new TextUtils.SimpleStringSplitter(':');
   splitter.setString(enabled);
   while(splitter.hasNext()){
    String component=splitter.next();
    if(expected.equalsIgnoreCase(component))return true;
   }
  }catch(Exception ignored){}
  return false;
 }

 private void refreshAccessibilityStatus(){
  if(accessibilityStatus==null)return;
  if(isPointerAccessibilityEnabled()){
   accessibilityStatus.setTextColor(0xFF80E0A0);
   accessibilityStatus.setText("Estado: ACTIVADO. El servicio de accesibilidad del puntero está habilitado.");
  }else{
   accessibilityStatus.setTextColor(0xFFFFD180);
   accessibilityStatus.setText("Estado: NO ACTIVADO. Pulsa el botón y busca “JG TV Bridge Agent” en Accesibilidad. Si esa sección no existe en el televisor, este firmware podría no permitir activar el puntero mediante este método.");
  }
 }

 private String getInstalledVersion(){
  try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}
  catch(Exception e){return "desconocida";}
 }

 private void generateQr(){
  String secret=randomHex(8);
  prefs.edit().putString("pair_secret",secret).apply();
  String ip=getIp();
  try{
   org.json.JSONObject j=new org.json.JSONObject()
    .put("type","JGTVBRIDGE_PAIR")
    .put("v",1)
    .put("host",ip)
    .put("port",8765)
    .put("deviceId",prefs.getString("device_id",""))
    .put("pairSecret",secret)
    .put("deviceName",android.os.Build.MODEL);
   BitMatrix m=new MultiFormatWriter().encode(j.toString(),BarcodeFormat.QR_CODE,420,420);
   Bitmap b=Bitmap.createBitmap(420,420,Bitmap.Config.RGB_565);
   for(int x=0;x<420;x++)for(int y=0;y<420;y++)b.setPixel(x,y,m.get(x,y)?Color.BLACK:Color.WHITE);
   qr.setImageBitmap(b);
   info.setText("Servidor local: "+ip+":8765\nEscanea este QR desde JG TV Bridge en tu Redmi. El código se utiliza una sola vez.");
  }catch(Exception e){
   info.setText("No se pudo generar QR: "+e.getMessage());
  }
 }

 private void refreshRecent(){
  String n=prefs.getString("paired_device",null);
  recent.setText(n==null?"Todavía no hay dispositivos vinculados":"Último dispositivo: "+n+"\nVinculación permanente guardada");
 }

 private void requestReconnect(){
  if(prefs.getString("paired_device",null)==null){
   info.setText("Todavía no hay dispositivo reciente. Escanea primero el QR.");
   return;
  }
  prefs.edit().putBoolean("connect_requested",true).apply();
  info.setText("Esperando conexión de "+prefs.getString("paired_device","Redmi")+". El móvil debe estar encendido y tener JG TV Bridge disponible.");
 }

 private String getIp(){
  try{
   WifiManager w=(WifiManager)getApplicationContext().getSystemService(WIFI_SERVICE);
   String s=Formatter.formatIpAddress(w.getConnectionInfo().getIpAddress());
   if(!"0.0.0.0".equals(s))return s;
  }catch(Exception ignored){}
  try{
   for(Enumeration<NetworkInterface> e=NetworkInterface.getNetworkInterfaces();e.hasMoreElements();){
    NetworkInterface n=e.nextElement();
    for(Enumeration<InetAddress>a=n.getInetAddresses();a.hasMoreElements();){
     InetAddress x=a.nextElement();
     if(!x.isLoopbackAddress()&&x instanceof Inet4Address)return x.getHostAddress();
    }
   }
  }catch(Exception ignored){}
  return "0.0.0.0";
 }

 private String randomHex(int count){
  byte[]b=new java.security.SecureRandom().generateSeed(count);
  StringBuilder s=new StringBuilder();
  for(byte v:b)s.append(String.format(Locale.US,"%02x",v&255));
  return s.toString();
 }
}
