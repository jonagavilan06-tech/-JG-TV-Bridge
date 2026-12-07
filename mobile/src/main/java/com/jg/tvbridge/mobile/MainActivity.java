package com.jg.tvbridge.mobile;
import android.app.Activity;
import android.os.Bundle;
import android.os.Build;
import androidx.core.content.ContextCompat;
import android.graphics.Color;
import android.view.Gravity;
import android.widget.*;
import android.content.*;
import com.google.zxing.integration.android.IntentIntegrator;
import com.google.zxing.integration.android.IntentResult;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
public class MainActivity extends Activity {
 private TextView status,device;private SharedPreferences prefs;
 @Override public void onCreate(Bundle b){super.onCreate(b);prefs=getSharedPreferences("paired_tv",MODE_PRIVATE);
 LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setPadding(28,28,28,28);root.setGravity(Gravity.CENTER_VERTICAL);root.setBackgroundColor(Color.rgb(15,23,42));
 TextView title=new TextView(this);title.setText("JG TV Bridge");title.setTextSize(27);title.setTextColor(Color.WHITE);root.addView(title);
 device=new TextView(this);device.setTextColor(Color.WHITE);device.setTextSize(17);device.setPadding(0,16,0,8);root.addView(device);
 Button scan=new Button(this);scan.setText("Vincular TV mediante QR");root.addView(scan);
 Button reconnect=new Button(this);reconnect.setText("Conectar con TV guardada");root.addView(reconnect);
 status=new TextView(this);status.setTextColor(Color.WHITE);status.setPadding(0,18,0,0);root.addView(status);
 setContentView(root);scan.setOnClickListener(v->scanQr());reconnect.setOnClickListener(v->reconnectSaved());updateDevice();if(hasPairing()){startBridgeService();reconnectSaved();}}
 private void startBridgeService(){try{Intent service=new Intent(this,ReconnectService.class);if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.O)ContextCompat.startForegroundService(this,service);else startService(service);}catch(RuntimeException e){if(status!=null)status.setText("La TV quedó vinculada, pero no se pudo iniciar la reconexión: "+e.getMessage());android.util.Log.e("JGTVBridge","Error al iniciar el servicio de reconexión",e);}}
 private boolean hasPairing(){return !prefs.getString("token","").isEmpty()&&!prefs.getString("host","").isEmpty();}
 private void updateDevice(){device.setText(hasPairing()?"TV vinculada: "+prefs.getString("tv_name","JG TV")+"\n"+prefs.getString("host","")+":"+prefs.getInt("port",8765):"No hay una TV vinculada todavía.");}
 private void scanQr(){IntentIntegrator i=new IntentIntegrator(this);i.setDesiredBarcodeFormats(IntentIntegrator.QR_CODE);i.setPrompt("Escanea el QR que aparece en tu televisor");i.setBeepEnabled(false);i.setOrientationLocked(true);i.initiateScan();}
 @Override protected void onActivityResult(int r,int c,Intent d){IntentResult result=IntentIntegrator.parseActivityResult(r,c,d);if(result!=null){if(result.getContents()!=null)pairFromQr(result.getContents());else status.setText("Escaneo cancelado.");return;}super.onActivityResult(r,c,d);}
 private void pairFromQr(String raw){try{JSONObject j=new JSONObject(raw);if(!"JGTVBRIDGE_PAIR".equals(j.optString("type"))||j.optInt("v")!=1)throw new Exception("Este QR no pertenece a JG TV Bridge.");String h=j.getString("host"),secret=j.getString("pairSecret");int p=j.getInt("port");status.setText("Vinculando con "+h+"...");
 new Thread(()->{HttpURLConnection c=null;String msg;try{URL u=new URL("http://"+h+":"+p+"/pair");c=(HttpURLConnection)u.openConnection();c.setRequestMethod("POST");c.setDoOutput(true);c.setConnectTimeout(7000);c.setReadTimeout(7000);c.setRequestProperty("Content-Type","application/json; charset=utf-8");JSONObject body=new JSONObject().put("pairSecret",secret).put("deviceName",android.os.Build.MODEL);byte[]bytes=body.toString().getBytes("UTF-8");c.setFixedLengthStreamingMode(bytes.length);OutputStream o=c.getOutputStream();o.write(bytes);o.close();int code=c.getResponseCode();InputStream in=code==200?c.getInputStream():c.getErrorStream();BufferedReader br=new BufferedReader(new InputStreamReader(in,"UTF-8"));StringBuilder sb=new StringBuilder();String line;while((line=br.readLine())!=null)sb.append(line);br.close();if(code!=200)throw new Exception("La TV rechazó el QR (HTTP "+code+"). Genera otro QR.");JSONObject response=new JSONObject(sb.toString());prefs.edit().putString("host",h).putInt("port",p).putString("token",response.getString("token")).putString("device_id",j.optString("deviceId")).putString("tv_name",j.optString("deviceName","JG TV")).apply();runOnUiThread(()->startBridgeService());msg="TV vinculada correctamente. Credenciales guardadas.";}catch(Exception e){msg="No se pudo vincular: "+e.getMessage();}finally{if(c!=null)c.disconnect();}final String m=msg;runOnUiThread(()->{status.setText(m);updateDevice();if(hasPairing())reconnectSaved();});}).start();
 }catch(Exception e){status.setText(e.getMessage());}}
 private void reconnectSaved(){if(!hasPairing()){status.setText("Primero vincula la TV mediante QR.");return;}String h=prefs.getString("host",""),t=prefs.getString("token","");int p=prefs.getInt("port",8765);status.setText("Buscando TV vinculada...");
 new Thread(()->{HttpURLConnection c=null;String msg;try{URL u=new URL("http://"+h+":"+p+"/status");c=(HttpURLConnection)u.openConnection();c.setConnectTimeout(5000);c.setReadTimeout(5000);c.setRequestProperty("X-JG-Token",t);int code=c.getResponseCode();InputStream in=code==200?c.getInputStream():c.getErrorStream();BufferedReader br=new BufferedReader(new InputStreamReader(in,"UTF-8"));StringBuilder sb=new StringBuilder();String line;while((line=br.readLine())!=null)sb.append(line);br.close();if(code==200)msg="Conectada y verificada.\n"+new JSONObject(sb.toString()).toString(2);else msg="La TV respondió HTTP "+code+". Comprueba la vinculación.";}catch(Exception e){msg="TV no disponible ahora. Se conservaron los datos; intenta cuando esté encendida y en la misma Wi-Fi. ("+e.getMessage()+")";}finally{if(c!=null)c.disconnect();}final String m=msg;runOnUiThread(()->status.setText(m));}).start();}
}