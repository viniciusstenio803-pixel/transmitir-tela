package com.vini.tela;
import android.app.*; import android.content.*; import android.media.projection.MediaProjectionManager;
import android.net.Uri; import android.os.*; import android.view.*; import android.widget.*; import java.util.Random;
public class MainActivity extends Activity {
  TextView info; Button btn; Handler h = new Handler(); String id;
  protected void onCreate(Bundle b) {
    super.onCreate(b);
    SharedPreferences sp = getSharedPreferences("t", 0);
    id = sp.getString("id", null);
    if (id == null) { id = "tela-" + Long.toString(Math.abs(new Random().nextLong()), 36).substring(0, 8); sp.edit().putString("id", id).apply(); }
    LinearLayout l = new LinearLayout(this); l.setOrientation(1); l.setPadding(50,120,50,50); l.setGravity(Gravity.CENTER_HORIZONTAL);
    TextView t = new TextView(this); t.setText("Transmitir Tela"); t.setTextSize(28);
    TextView lk = new TextView(this); lk.setTextSize(16); lk.setTextIsSelectable(true); lk.setPadding(0,40,0,10);
    lk.setText("Seu link (é sempre o mesmo):\n" + link());
    Button share = new Button(this); share.setText("1. Enviar link");
    share.setOnClickListener(v -> startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link()), "Enviar link")));
    btn = new Button(this);
    btn.setOnClickListener(v -> {
      if (CaptureService.running) { stopService(new Intent(this, CaptureService.class)); h.postDelayed(this::update, 300); return; }
      if (Build.VERSION.SDK_INT >= 23 && !android.provider.Settings.canDrawOverlays(this)) { Toast.makeText(this, "Ative \"Sobrepor a outros apps\" para o Transmitir Tela e volte", Toast.LENGTH_LONG).show(); startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))); return; }
      if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS", "android.permission.RECORD_AUDIO"}, 2); else if (Build.VERSION.SDK_INT >= 23) requestPermissions(new String[]{"android.permission.RECORD_AUDIO"}, 2);
      startActivityForResult(((MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE)).createScreenCaptureIntent(), 1);
    });
    info = new TextView(this); info.setTextSize(11); info.setTextIsSelectable(true); info.setPadding(0,40,0,40);
    l.addView(t); l.addView(lk); l.addView(share); l.addView(btn); l.addView(info); setContentView(l);
    try {
      PowerManager pm = (PowerManager)getSystemService(POWER_SERVICE);
      if (Build.VERSION.SDK_INT >= 23 && !pm.isIgnoringBatteryOptimizations(getPackageName()))
        startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())));
    } catch (Exception e) {}
  }
  String link() { return BuildConfig.VIEWER + "?id=" + id; } String readLog() { try { StringBuilder sb = new StringBuilder(); java.io.BufferedReader br = new java.io.BufferedReader(new java.io.FileReader(new java.io.File(getFilesDir(), "log.txt"))); String s; while ((s = br.readLine()) != null) if (s.contains(" F ") || s.contains(" E ") || s.contains("Check") || s.contains("Exception")) sb.append(s).append("\n"); br.close(); String r = sb.toString(); return r.length() > 3000 ? r.substring(r.length() - 3000) : r; } catch (Exception e) { return ""; } }
  protected void onResume() { super.onResume(); update(); }
  protected void onActivityResult(int req, int res, Intent data) {
    if (req == 1 && res == RESULT_OK) {
      Intent i = new Intent(this, CaptureService.class).putExtra("code", res).putExtra("data", data).putExtra("id", id);
      if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
      h.postDelayed(this::update, 500);
    }
  }
  void update() {
    h.removeCallbacksAndMessages(null);
    if (CaptureService.running) {
      info.setText("Transmitindo!\nStatus: " + CaptureService.status + "\n\nPode sair do app, a transmissão continua.");
      btn.setText("Parar transmissão"); h.postDelayed(this::update, 1500);
    } else { info.setText(readLog()); btn.setText("2. Transmitir"); }
  }
}
