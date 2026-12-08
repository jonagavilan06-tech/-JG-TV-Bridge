package com.jg.tvbridge.agent;
// Release rebuild for JG TV Bridge pointer accessibility and app icons.
import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.view.Gravity;
import android.widget.*;
import android.content.*;
import android.content.pm.PackageManager;
import rikka.shizuku.Shizuku;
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
 private TextView pointerActionStatus;
 private static final int SHIZUKU_PERMISSION_REQUEST = 4102;
 private final Shizuku.OnRequestPermissionResultListener shizukuPermissionListener = (requestCode, grantResult) -> {
  if(requestCode!=SHIZUKU_PERMISSION_REQUEST)return;
  if(grantResult==PackageManager.PERMISSION_GRANTED){
   if(pointerActionStatus!=null)pointerActionStatus.setText("Shizuku autorizado. Ejecutando selección…");
   performPointerSelectionWithPermission();
  }else if(pointerActionStatus!=null){
   pointerActionStatus.setText("Permiso de Shizuku denegado. Autoriza JG TV Bridge desde la ventana de Shizuku.");
  }
 };

 @Override public void onCreate(Bundle b){
  super.onCreate(b);
  prefs=getSharedPreferences("bridge",MODE_PRIVATE);
  Shizuku.addRequestPermissionResultListener(shizukuPermissionListener);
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
  accessibilityTitle.setText("PERMISO DEL PUNTERO FLOTANTE");
  root.addView(accessibilityTitle);

  accessibilityStatus=new TextView(this);
  accessibilityStatus.setTextColor(0xFFFFD180);
  accessibilityStatus.setTextSize(14);
  accessibilityStatus.setPadding(0,4,0,8);
  root.addView(accessibilityStatus);

  TextView accessibilityHelp=new TextView(this);
  accessibilityHelp.setTextColor(0xFFB0BEC5);
  accessibilityHelp.setTextSize(13);
  accessibilityHelp.setText("Para mostrar la flecha sobre otras aplicaciones, permite que JG TV Bridge Agent se muestre encima de otras aplicaciones. Los clics y gestos remotos siguen necesitando el servicio de Accesibilidad.");
  root.addView(accessibilityHelp);

  Button accessibility=new Button(this);
  accessibility.setText("Mostrar / activar flecha");
  root.addView(accessibility);
  accessibility.setOnClickListener(v->requestOverlayPermission());

  TextView pointerControlsTitle=new TextView(this);
  pointerControlsTitle.setTextColor(Color.WHITE);
  pointerControlsTitle.setTextSize(18);
  pointerControlsTitle.setPadding(0,18,0,6);
  pointerControlsTitle.setText("CONTROLES DE LA FLECHA");
  root.addView(pointerControlsTitle);

  pointerActionStatus=new TextView(this);
  pointerActionStatus.setTextColor(0xFFB0BEC5);
  pointerActionStatus.setTextSize(13);
  pointerActionStatus.setPadding(0,4,0,8);
  pointerActionStatus.setText("OK utiliza Shizuku para tocar en la posición actual de la flecha.");
  root.addView(pointerActionStatus);

  Button selectPointer=new Button(this);
  selectPointer.setText("OK / SELECCIONAR");
  root.addView(selectPointer);
  selectPointer.setOnClickListener(v->performPointerSelection());

  Button hidePointer=new Button(this);
  hidePointer.setText("OCULTAR FLECHA");
  root.addView(hidePointer);
  hidePointer.setOnClickListener(v->hidePointer());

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

  // Coloca la información de conexión y el QR inmediatamente debajo del título.
  // Así el código queda visible sin tener que recorrer todos los controles.
  root.removeView(info);
  root.removeView(qr);
  root.removeView(newQr);
  root.addView(info,2);
  root.addView(qr,3);
  root.addView(newQr,4);

  NeonUi.apply(root);
  ScrollView scroll=new ScrollView(this);
  scroll.setFillViewport(true);
  scroll.setSmoothScrollingEnabled(true);
  scroll.setVerticalScrollBarEnabled(true);
  scroll.addView(root,new ScrollView.LayoutParams(
    ScrollView.LayoutParams.MATCH_PARENT,
    ScrollView.LayoutParams.WRAP_CONTENT
  ));
  setContentView(scroll);
  newQr.setOnClickListener(v->generateQr());
  reconnect.setOnClickListener(v->requestReconnect());
  refreshRecent();
  refreshPointerStatus();
  generateQr();
  TvAgentUpdater.check(this,updateInfo,updateButton);
 }

 @Override protected void onResume(){
  super.onResume();
  refreshPointerStatus();
 }

 private void performPointerSelection(){
  if(!PointerOverlayService.isAvailable()){
   if(pointerActionStatus!=null)pointerActionStatus.setText("La flecha no está activa. Pulsa primero “Mostrar / activar flecha”.");
   return;
  }
  if(!Shizuku.pingBinder()){
   if(pointerActionStatus!=null)pointerActionStatus.setText("Shizuku no está activo. Inícialo desde Termux y vuelve a pulsar OK.");
   return;
  }
  try{
   if(Shizuku.checkSelfPermission()!=PackageManager.PERMISSION_GRANTED){
    if(pointerActionStatus!=null)pointerActionStatus.setText("Solicitando autorización de Shizuku para ejecutar el toque…");
    Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST);
    return;
   }
   performPointerSelectionWithPermission();
  }catch(Exception error){
   if(pointerActionStatus!=null)pointerActionStatus.setText("No se pudo solicitar Shizuku: "+error.getMessage());
  }
 }

 private void performPointerSelectionWithPermission(){
  int[] position=PointerOverlayService.getPointerPosition();
  if(position==null){
   if(pointerActionStatus!=null)pointerActionStatus.setText("No se pudo leer la posición de la flecha. Muévela y vuelve a intentar.");
   return;
  }
  new Thread(()->{
   int exitCode=-1;
   String errorMessage=null;
   try{
    java.lang.reflect.Method newProcessMethod=Shizuku.class.getDeclaredMethod("newProcess",String[].class,String[].class,String.class);
    newProcessMethod.setAccessible(true);
    Process process=(Process)newProcessMethod.invoke(null,new String[]{"/system/bin/input","tap",String.valueOf(position[0]),String.valueOf(position[1])},null,null);
    exitCode=process.waitFor();
   }catch(Exception error){errorMessage=error.getMessage();}
   final int result=exitCode;
   final String error=errorMessage;
   runOnUiThread(()->{
    if(pointerActionStatus==null)return;
    if(result==0)pointerActionStatus.setText("Selección enviada en X="+position[0]+", Y="+position[1]+".");
    else pointerActionStatus.setText("No se pudo ejecutar el toque mediante Shizuku"+(error==null?" (código "+result+")":": "+error));
   });
  },"JGTVBridgeShizukuTap").start();
 }

 private void hidePointer(){
  prefs.edit().putBoolean("pointer_hidden",true).apply();
  stopService(new Intent(this,PointerOverlayService.class));
  RemoteAccessibilityService.setPointerVisible(false);
  if(pointerActionStatus!=null)pointerActionStatus.setText("Flecha oculta. Para mostrarla otra vez, pulsa “Mostrar / activar flecha”.");
 }

 private boolean hasOverlayPermission(){
  if(android.os.Build.VERSION.SDK_INT<23)return true;
  try{return Settings.canDrawOverlays(this);}
  catch(Exception ignored){return false;}
 }

 private void requestOverlayPermission(){
  if(hasOverlayPermission()){
   if(!prefs.getBoolean("pointer_hidden",false))startPointerOverlay();
   refreshPointerStatus();
   if(info!=null)info.setText("Permiso de superposición ya concedido. El puntero flotante está habilitado.");
   return;
  }

  try{
   Intent intent=new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION);
   intent.setData(android.net.Uri.parse("package:"+getPackageName()));
   startActivity(intent);
   if(info!=null)info.setText("Busca y autoriza “Mostrar sobre otras aplicaciones” para JG TV Bridge Agent. Al volver, la aplicación comprobará el permiso.");
   return;
  }catch(Exception ignored){}

  try{
   Intent fallback=new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION);
   startActivity(fallback);
   if(info!=null)info.setText("El televisor abrió la configuración general de superposición. Si no aparece una autorización para JG TV Bridge Agent, el firmware puede bloquear este permiso.");
  }catch(Exception ignored){
   if(info!=null)info.setText("Este televisor no permite abrir la pantalla de autorización de superposición. No se puede conceder el permiso desde la aplicación.");
  }
 }

 private void startPointerOverlay(){
  if(!hasOverlayPermission())return;
  prefs.edit().putBoolean("pointer_hidden",false).apply();
  RemoteAccessibilityService.setPointerVisible(true);
  try{startService(new Intent(this,PointerOverlayService.class));}
  catch(Exception ignored){}
 }

 private void refreshPointerStatus(){
  if(accessibilityStatus==null)return;
  if(hasOverlayPermission()){
   startPointerOverlay();
   accessibilityStatus.setTextColor(0xFF80E0A0);
   accessibilityStatus.setText("Superposición: AUTORIZADA. La flecha puede mostrarse sobre otras aplicaciones. Clics y gestos: requieren Accesibilidad.");
  }else{
   accessibilityStatus.setTextColor(0xFFFFD180);
   accessibilityStatus.setText("Superposición: NO AUTORIZADA. Pulsa el botón para solicitar el permiso del puntero flotante.");
  }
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

 @Override protected void onDestroy(){
  Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener);
  super.onDestroy();
 }

 private String randomHex(int count){
  byte[]b=new java.security.SecureRandom().generateSeed(count);
  StringBuilder s=new StringBuilder();
  for(byte v:b)s.append(String.format(Locale.US,"%02x",v&255));
  return s.toString();
 }
}
