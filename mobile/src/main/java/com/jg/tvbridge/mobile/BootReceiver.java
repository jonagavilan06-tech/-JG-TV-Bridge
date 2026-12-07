package com.jg.tvbridge.mobile;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
public class BootReceiver extends BroadcastReceiver {
 @Override public void onReceive(Context c,Intent i){
  if(Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())){
   android.content.SharedPreferences p=c.getSharedPreferences("paired_tv",Context.MODE_PRIVATE);
   if(!p.getString("token","").isEmpty())c.startService(new Intent(c,ReconnectService.class));
  }
 }
}