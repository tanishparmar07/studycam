package com.tanish.studycam2;

import android.content.Context;

import org.webrtc.DataChannel;
import org.webrtc.DefaultVideoDecoderFactory;
import org.webrtc.DefaultVideoEncoderFactory;
import org.webrtc.EglBase;
import org.webrtc.IceCandidate;
import org.webrtc.MediaStream;
import org.webrtc.PeerConnection;
import org.webrtc.PeerConnectionFactory;
import org.webrtc.RtpParameters;
import org.webrtc.RtpReceiver;
import org.webrtc.RtpSender;
import org.webrtc.RtpTransceiver;
import org.webrtc.SdpObserver;
import org.webrtc.SessionDescription;
import org.webrtc.audio.AudioDeviceModule;
import org.webrtc.audio.JavaAudioDeviceModule;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

final class Rtc {
    private Rtc() {}

    static PeerConnectionFactory factory;
    static EglBase egl;

    static synchronized void init(Context c) {
        if (factory != null) return;
        Context app = c.getApplicationContext();
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(app).createInitializationOptions());
        egl = EglBase.create();
        AudioDeviceModule adm = JavaAudioDeviceModule.builder(app)
            .setUseHardwareAcousticEchoCanceler(true)
            .setUseHardwareNoiseSuppressor(true)
            .createAudioDeviceModule();
        factory = PeerConnectionFactory.builder()
            .setAudioDeviceModule(adm)
            .setVideoEncoderFactory(new DefaultVideoEncoderFactory(egl.getEglBaseContext(), true, true))
            .setVideoDecoderFactory(new DefaultVideoDecoderFactory(egl.getEglBaseContext()))
            .createPeerConnectionFactory();
    }

    static PeerConnection.RTCConfiguration config() {
        List<PeerConnection.IceServer> s = new ArrayList<>();
        s.add(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer());
        s.add(PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer());
        s.add(PeerConnection.IceServer.builder("stun:global.stun.twilio.com:3478").createIceServer());
        String[] turn = {"turn:openrelay.metered.ca:80", "turn:openrelay.metered.ca:443", "turn:openrelay.metered.ca:443?transport=tcp"};
        for (String u : turn) {
            s.add(PeerConnection.IceServer.builder(u).setUsername("openrelayproject").setPassword("openrelayproject").createIceServer());
        }
        PeerConnection.RTCConfiguration c = new PeerConnection.RTCConfiguration(s);
        c.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN;
        c.continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_ONCE;
        return c;
    }

    static String text(DataChannel.Buffer b) {
        ByteBuffer d = b.data;
        byte[] by = new byte[d.remaining()];
        d.get(by);
        return new String(by, StandardCharsets.UTF_8);
    }

    static void sendText(DataChannel dc, String s) {
        try {
            if (dc != null && dc.state() == DataChannel.State.OPEN) {
                dc.send(new DataChannel.Buffer(ByteBuffer.wrap(s.getBytes(StandardCharsets.UTF_8)), false));
            }
        } catch (Exception ignored) {
        }
    }

    static void tune(RtpSender sender, boolean saver) {
        try {
            RtpParameters p = sender.getParameters();
            for (RtpParameters.Encoding e : p.encodings) {
                e.maxBitrateBps = saver ? 600000 : 1500000;
                e.maxFramerate = saver ? 15 : 24;
            }
            sender.setParameters(p);
        } catch (Exception ignored) {
        }
    }

    static class Pc implements PeerConnection.Observer {
        @Override public void onSignalingChange(PeerConnection.SignalingState s) { }
        @Override public void onIceConnectionChange(PeerConnection.IceConnectionState s) { }
        @Override public void onIceConnectionReceivingChange(boolean b) { }
        @Override public void onIceGatheringChange(PeerConnection.IceGatheringState s) { }
        @Override public void onIceCandidate(IceCandidate c) { }
        @Override public void onIceCandidatesRemoved(IceCandidate[] c) { }
        @Override public void onAddStream(MediaStream m) { }
        @Override public void onRemoveStream(MediaStream m) { }
        @Override public void onDataChannel(DataChannel d) { }
        @Override public void onRenegotiationNeeded() { }
        public void onAddTrack(RtpReceiver r, MediaStream[] m) { }
        public void onTrack(RtpTransceiver t) { }
        public void onConnectionChange(PeerConnection.PeerConnectionState s) { }
    }

    static class Sdp implements SdpObserver {
        @Override public void onCreateSuccess(SessionDescription d) { }
        @Override public void onSetSuccess() { }
        @Override public void onCreateFailure(String e) { }
        @Override public void onSetFailure(String e) { }
    }

    static class Dc implements DataChannel.Observer {
        @Override public void onBufferedAmountChange(long l) { }
        @Override public void onStateChange() { }
        @Override public void onMessage(DataChannel.Buffer b) { }
    }
}
