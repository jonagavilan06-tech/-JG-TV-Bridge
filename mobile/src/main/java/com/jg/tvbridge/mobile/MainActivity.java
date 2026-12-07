package com.jg.tvbridge.mobile;
import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.view.ViewGroup;
import android.widget.*;
import org.json.JSONObject;
import java.io.*;
import java.net.*;

public class MainActivity extends Activity {
 private EditText ip, port, token;
 private TextView status;
 @Override public void onCreate(Bundle b) {
  super.onCreate(b);
  LinearLayout root=new LinearLayout(this); root.setOrientation(1); root.setPadding(28,28,28,28); root.setBackgroundColor(Color.rgb(15,23,42));
  TextView title=new TextView(this); title.setText("JG TV Bridge"); title.setTextSize(27); title.setTextColor(Color.WHITE); root.addView(title);
  ip=field(root,"IP del televisor"); port=field(root,"Puerto"); port.setText("8765"); token=field(root,"Token del agente TV");
  Button connect=new Button(this); connect.setText("Conectar y consultar estado"); root.addView(connect);
  status=new TextView(this); status.setTextColor(Color.WHITE); status.setText("Introduce los datos que muestra el agente en el televisor."); root.addView(status);
  setContentView(root);
  connect.setOnClickListener(v->connect());
 }
 private EditText field(LinearLayout root,String hint) {
  EditText e=new EditText(this); e.setSingleLine(true); e.setHint(hint); e.setTextColor(Color.WHITE); e.setHintTextColor(0xFFB0BEC5); root.addView(e,new LinearLayout.LayoutParams(-1,-2)); return e;
 }
 private void connect() {
  final String h=ip.getText().toString().trim(), p=port.getText().toString().trim(), t=token.getText().toString().trim();
  if(h.isEmpty()||p.isEmpty()||t.isEmpty()){status.setText("Completa IP, puerto y token.");return;}
  status.setText("Conectando...");
  new Thread(()->{
   String out; HttpURLConnection c=null;
   try {
    URL u=new URL("http://"+h+":"+Integer.parseInt(p)+"/status");
    c=(HttpURLConnection)u.openConnection(); c.setConnectTimeout(4000); c.setReadTimeout(4000); c.setRequestProperty("X-JG-Token",t);
    int code=c.getResponseCode(); InputStream stream=code>=200&&code<300?c.getInputStream():c.getErrorStream();
    BufferedReader r=new BufferedReader(new InputStreamReader(stream)); StringBuilder s=new StringBuilder(); String line; while((line=r.readLine())!=null)s.append(line); r.close();
    out=code==200?"Conexión verificada\n"+new JSONObject(s.toString()).toString(2):"Respuesta HTTP "+code+". Comprueba el token.";
   } catch(Exception e){out="No se pudo conectar: "+e.getMessage();}
   finally{if(c!=null)c.disconnect();}
   final String result=out; runOnUiThread(()->status.setText(result));
  }).start();
 }
}
