package com.vini.tela;
import android.app.*; import android.content.*; import android.os.*; import android.util.DisplayMetrics;
import org.json.*; import org.webrtc.*; import okhttp3.*;
import java.util.*;
public class CaptureService extends Service {
  static volatile boolean running; static volatile String status = "conectando..."; static String id = "";
  EglBase egl; PeerConnectionFactory f; VideoCapturer cap; VideoTrack track; SurfaceTextureHelper sth;
  WebSocket ws; Handler hb = new Handler(Looper.getMainLooper());
  Map<String, PeerConnection> pcs = new HashMap<>();
  public IBinder onBind(Intent i) { return null; }
  public int onStartCommand(Intent intent, int fl, int sid) {
    NotificationManager nm = (NotificationManager)getSystemService(NOTIFICATION_SERVICE);
    Notification.Builder nb = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, "t") : new Notification.Builder(this);
    if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel("t","Transmissão",NotificationManager.IMPORTANCE_LOW));
    Notification n = nb.setContentTitle("Transmitindo a tela").setSmallIcon(android.R.drawable.ic_menu_share).build();
    if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, 32); else startForeground(1, n);
    id = "tela-" + Long.toString(Math.abs(new Random().nextLong()), 36).substring(0, 8);
    running = true; status = "conectando...";
    egl = EglBase.create();
    PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(getApplicationContext()).createInitializationOptions());
    f = PeerConnectionFactory.builder()
      .setVideoEncoderFactory(new DefaultVideoEncoderFactory(egl.getEglBaseContext(), true, true))
      .setVideoDecoderFactory(new DefaultVideoDecoderFactory(egl.getEglBaseContext())).createPeerConnectionFactory();
    cap = new ScreenCapturerAndroid(intent.getParcelableExtra("data"), new android.media.projection.MediaProjection.Callback(){ public void onStop(){ stopSelf(); } });
    VideoSource src = f.createVideoSource(true);
    sth = SurfaceTextureHelper.create("cap", egl.getEglBaseContext());
    cap.initialize(sth, this, src.getCapturerObserver());
    DisplayMetrics dm = getResources().getDisplayMetrics();
    int w = dm.widthPixels, h = dm.heightPixels; if (w > 1080) { h = h*1080/w; w = 1080; }
    cap.startCapture(w & ~1, h & ~1, 30);
    track = f.createVideoTrack("tela", src);
    connect();
    return START_NOT_STICKY;
  }
  void connect() {
    String url = "wss://0.peerjs.com/peerjs?key=peerjs&id=" + id + "&token=" + new Random().nextInt(999999) + "&version=1.5.4";
    ws = new OkHttpClient().newWebSocket(new Request.Builder().url(url).build(), new WebSocketListener() {
      public void onMessage(WebSocket s, String text) { try { handle(new JSONObject(text)); } catch (Exception e) {} }
      public void onFailure(WebSocket s, Throwable t, Response r) { status = "sem conexão, tentando de novo..."; if (running) hb.postDelayed(CaptureService.this::connect, 3000); }
    });
    hb.postDelayed(beat, 5000);
  }
  Runnable beat = new Runnable() { public void run() { if (!running) return; ws.send("{\"type\":\"HEARTBEAT\"}"); hb.postDelayed(this, 5000); } };
  void send(String type, String dst, JSONObject payload) throws JSONException {
    ws.send(new JSONObject().put("type", type).put("dst", dst).put("payload", payload).toString());
  }
  void handle(JSONObject m) throws Exception {
    String type = m.getString("type");
    if (type.equals("OPEN")) status = "pronto — aguardando o computador abrir o link";
    if (type.equals("OFFER")) {
      JSONObject p = m.getJSONObject("payload"); String src = m.getString("src"); String cid = p.getString("connectionId");
      List<PeerConnection.IceServer> ice = Arrays.asList(
        PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
        PeerConnection.IceServer.builder("stun:stun.cloudflare.com:3478").createIceServer());
      PeerConnection.RTCConfiguration cfg = new PeerConnection.RTCConfiguration(ice);
      cfg.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN;
      PeerConnection pc = f.createPeerConnection(cfg, new PeerConnection.Observer() {
        public void onIceCandidate(IceCandidate c) { try { send("CANDIDATE", src, new JSONObject().put("type","media").put("connectionId",cid)
          .put("candidate", new JSONObject().put("candidate",c.sdp).put("sdpMid",c.sdpMid).put("sdpMLineIndex",c.sdpMLineIndex))); } catch (Exception e) {} }
        public void onIceConnectionChange(PeerConnection.IceConnectionState s) {
          if (s == PeerConnection.IceConnectionState.CONNECTED) status = "computador conectado ✓";
          if (s == PeerConnection.IceConnectionState.DISCONNECTED || s == PeerConnection.IceConnectionState.FAILED) status = "computador desconectou"; }
        public void onSignalingChange(PeerConnection.SignalingState s) {}
        public void onIceConnectionReceivingChange(boolean b) {}
        public void onIceGatheringChange(PeerConnection.IceGatheringState s) {}
        public void onIceCandidatesRemoved(IceCandidate[] c) {}
        public void onAddStream(MediaStream s) {}
        public void onRemoveStream(MediaStream s) {}
        public void onDataChannel(DataChannel d) {}
        public void onRenegotiationNeeded() {}
        public void onAddTrack(RtpReceiver r, MediaStream[] s) {}
      });
      pcs.put(cid, pc);
      pc.setRemoteDescription(new Sdp() { public void onSetSuccess() {
        for (RtpTransceiver t : pc.getTransceivers()) if (t.getMediaType() == MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO) {
          t.setDirection(RtpTransceiver.RtpTransceiverDirection.SEND_ONLY); t.getSender().setTrack(track, false); t.getSender().setStreams(Collections.singletonList("tela")); break; }
        pc.createAnswer(new Sdp() { public void onCreateSuccess(SessionDescription d) {
          pc.setLocalDescription(new Sdp(), d);
          try { send("ANSWER", src, new JSONObject().put("type","media").put("connectionId",cid).put("browser","android")
            .put("sdp", new JSONObject().put("type","answer").put("sdp", d.description))); } catch (Exception e) {}
        }}, new MediaConstraints());
      }}, new SessionDescription(SessionDescription.Type.OFFER, p.getJSONObject("sdp").getString("sdp")));
    }
    if (type.equals("CANDIDATE")) {
      JSONObject p = m.getJSONObject("payload"); PeerConnection pc = pcs.get(p.getString("connectionId"));
      JSONObject c = p.getJSONObject("candidate");
      if (pc != null) pc.addIceCandidate(new IceCandidate(c.optString("sdpMid"), c.optInt("sdpMLineIndex"), c.getString("candidate")));
    }
  }
  static class Sdp implements SdpObserver {
    public void onCreateSuccess(SessionDescription d) {} public void onSetSuccess() {}
    public void onCreateFailure(String e) {} public void onSetFailure(String e) {}
  }
  public void onDestroy() {
    running = false; hb.removeCallbacksAndMessages(null);
    try { if (ws != null) ws.close(1000, "fim"); } catch (Exception e) {}
    for (PeerConnection pc : pcs.values()) pc.close();
    try { cap.stopCapture(); } catch (Exception e) {}
    cap.dispose(); sth.dispose();
    super.onDestroy();
  }
}
