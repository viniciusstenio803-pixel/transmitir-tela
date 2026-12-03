package com.vini.tela;
import android.app.*; import android.content.*; import android.media.projection.MediaProjectionManager;
import android.os.*; import android.view.*; import android.widget.*;
public class MainActivity extends Activity {
  TextView info; Button btn, share; Handler h = new Handler();
  protected void onCreate(Bundle b) {
    super.onCreate(b);
    LinearLayout l = new LinearLayout(this); l.setOrientation(1); l.setPadding(50,120,50,50); l.setGravity(Gravity.CENTER_HORIZONTAL);
    TextView t = new TextView(this); t.setText("Transmitir Tela"); t.setTextSize(28);
    info = new TextView(this); info.setTextSize(18); info.setTextIsSelectable(true); info.setPadding(0,40,0,40);
    btn = new Button(this); share = new Button(this); share.setText("Enviar link");
    btn.setOnClickListener(v -> {
      if (CaptureService.running) { stopService(new Intent(this, CaptureService.class)); h.postDelayed(this::update, 300); return; }
      if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 2);
      startActivityForResult(((MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE)).createScreenCaptureIntent(), 1);
    });
    share.setOnClickListener(v -> startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link()), "Enviar link")));
    l.addView(t); l.addView(btn); l.addView(info); l.addView(share); setContentView(l);
  }
  String link() { return BuildConfig.VIEWER + "?id=" + CaptureService.id; }
  protected void onResume() { super.onResume(); update(); }
  protected void onActivityResult(int req, int res, Intent data) {
    if (req == 1 && res == RESULT_OK) {
      Intent i = new Intent(this, CaptureService.class).putExtra("code", res).putExtra("data", data);
      if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
      h.postDelayed(this::update, 500);
    }
  }
  void update() {
    if (CaptureService.running) {
      info.setText("Transmitindo!\n\nStatus: " + CaptureService.status + "\n\nLink para abrir no computador:\n" + link());
      btn.setText("Parar"); share.setVisibility(View.VISIBLE); h.postDelayed(this::update, 1500);
    } else { info.setText("Toque em Transmitir para começar."); btn.setText("Transmitir"); share.setVisibility(View.GONE); }
  }
}
