package com.vini.tela;
import android.app.*; import android.content.*; import android.graphics.*; import android.hardware.display.*;
import android.media.*; import android.media.projection.*; import android.os.*; import android.util.*;
import android.view.*; import android.webkit.*; import java.io.ByteArrayOutputStream; import java.nio.ByteBuffer;
public class CaptureService extends Service {
  static volatile boolean running; static volatile String status = "conectando..."; static String id = "";
  static volatile String frame = ""; static volatile int seq = 0;
  MediaProjection mp; VirtualDisplay vd; ImageReader ir; HandlerThread ht; WebView wv; WindowManager wm; long lastT;
  static final String PAGE = "<!doctype html><html><body><script src=\"https://cdn.jsdelivr.net/npm/peerjs@1.5.4/dist/peerjs.min.js\"></script><script>"
    + "var ICE=[{urls:'stun:stun.cloudflare.com:3478'},{urls:'stun:stun.relay.metered.ca:80'},{urls:['turn:global.relay.metered.ca:80','turn:global.relay.metered.ca:80?transport=tcp','turn:global.relay.metered.ca:443','turns:global.relay.metered.ca:443?transport=tcp'],username:'6d7ea127b8a100ac547da463',credential:'H9rDYVzu8bcXz5D9'}];"
    + "var conns=[],last=0;function start(){var p=new Peer(A.id(),{config:{iceServers:ICE}});"
    + "p.on('open',function(){A.status('pronto, aguardando o computador abrir o link')});"
    + "p.on('connection',function(c){c.on('open',function(){conns.push(c);A.status('computador conectado')});c.on('close',function(){var i=conns.indexOf(c);if(i>=0)conns.splice(i,1);A.status('computador desconectou')})});"
    + "p.on('disconnected',function(){setTimeout(function(){try{p.reconnect()}catch(e){}},2000)});"
    + "p.on('error',function(e){A.status('erro: '+e.type);if(e.type=='unavailable-id'||e.type=='network'||e.type=='server-error'){p.destroy();setTimeout(start,4000)}});}"
    + "start();setInterval(function(){if(!conns.length)return;var n=A.seq();if(n==last)return;last=n;var f=A.frame();"
    + "conns.forEach(function(c){try{if(!c.dataChannel||c.dataChannel.bufferedAmount<2000000)c.send(f)}catch(e){}})},80);"
    + "</script></body></html>";
  public IBinder onBind(Intent i) { return null; }
  public int onStartCommand(Intent intent, int fl, int sid) {
    try { Runtime.getRuntime().exec(new String[]{"logcat","-c"}).waitFor(); Runtime.getRuntime().exec(new String[]{"logcat","-f",getFilesDir()+"/log.txt","--pid="+android.os.Process.myPid()}); } catch (Exception e) {}
    NotificationManager nm = (NotificationManager)getSystemService(NOTIFICATION_SERVICE);
    Notification.Builder nb = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, "t") : new Notification.Builder(this);
    if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel("t","Transmissão",NotificationManager.IMPORTANCE_LOW));
    Notification n = nb.setContentTitle("Transmitindo a tela").setSmallIcon(android.R.drawable.ic_menu_share).build();
    if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, 32); else startForeground(1, n);
    if (running) return START_NOT_STICKY;
    id = intent.getStringExtra("id"); running = true; status = "conectando...";
    mp = ((MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE)).getMediaProjection(intent.getIntExtra("code", 0), (Intent) intent.getParcelableExtra("data"));
    ht = new HandlerThread("cap"); ht.start(); Handler hd = new Handler(ht.getLooper());
    mp.registerCallback(new MediaProjection.Callback() { public void onStop() { stopSelf(); } }, hd);
    DisplayMetrics dm = getResources().getDisplayMetrics();
    int w = dm.widthPixels, h = dm.heightPixels; if (w > 720) { h = h * 720 / w; w = 720; } w &= ~1; h &= ~1;
    final int W = w, H = h;
    ir = ImageReader.newInstance(W, H, PixelFormat.RGBA_8888, 2);
    ir.setOnImageAvailableListener(r -> {
      Image img = null;
      try {
        img = r.acquireLatestImage(); if (img == null) return;
        long now = SystemClock.uptimeMillis(); if (now - lastT < 90) return; lastT = now;
        Image.Plane p = img.getPlanes()[0]; ByteBuffer buf = p.getBuffer();
        int ps = p.getPixelStride(), rs = p.getRowStride();
        Bitmap bm = Bitmap.createBitmap(rs / ps, H, Bitmap.Config.ARGB_8888); bm.copyPixelsFromBuffer(buf);
        Bitmap crop = Bitmap.createBitmap(bm, 0, 0, W, H);
        ByteArrayOutputStream o = new ByteArrayOutputStream(); crop.compress(Bitmap.CompressFormat.JPEG, 55, o);
        frame = Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP); seq++;
        if (crop != bm) crop.recycle(); bm.recycle();
      } catch (Exception e) {} finally { if (img != null) img.close(); }
    }, hd);
    vd = mp.createVirtualDisplay("tela", W, H, dm.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, ir.getSurface(), null, hd);
    startWeb();
    return START_NOT_STICKY;
  }
  public class Bridge {
    @JavascriptInterface public String id() { return id; }
    @JavascriptInterface public String frame() { return frame; }
    @JavascriptInterface public int seq() { return seq; }
    @JavascriptInterface public void status(String s) { status = s; }
  }
  void startWeb() {
    wm = (WindowManager)getSystemService(WINDOW_SERVICE);
    wv = new WebView(this);
    wv.getSettings().setJavaScriptEnabled(true); wv.getSettings().setDomStorageEnabled(true);
    wv.addJavascriptInterface(new Bridge(), "A");
    WindowManager.LayoutParams lp = new WindowManager.LayoutParams(1, 1,
      Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT);
    lp.gravity = Gravity.TOP | Gravity.START;
    try { wm.addView(wv, lp); } catch (Exception e) { wm = null; }
    wv.loadDataWithBaseURL("https://calm-bird-98fe.viniciusstenio803-6e1.workers.dev/", PAGE, "text/html", "utf-8", null);
  }
  public void onDestroy() {
    running = false;
    try { if (wv != null) { if (wm != null) wm.removeView(wv); wv.destroy(); } } catch (Exception e) {}
    try { if (vd != null) vd.release(); } catch (Exception e) {}
    try { if (mp != null) mp.stop(); } catch (Exception e) {}
    if (ht != null) ht.quitSafely();
    super.onDestroy();
  }
}
