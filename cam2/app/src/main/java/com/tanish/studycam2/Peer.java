package com.tanish.studycam2;

import android.os.Handler;
import android.os.Looper;

import org.webrtc.DataChannel;
import org.webrtc.MediaConstraints;
import org.webrtc.MediaStreamTrack;
import org.webrtc.PeerConnection;
import org.webrtc.RtpTransceiver;
import org.webrtc.SessionDescription;
import org.webrtc.VideoTrack;

/** One WebRTC connection. Waits for all network addresses to be found first, so the call is set up with just 2 messages. */
final class Peer {
    interface Cb {
        void sdp(String sdp);

        void state(String s);

        void data(String t);

        void video(VideoTrack t);
    }

    final PeerConnection pc;
    private DataChannel dc;
    private final Cb cb;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean sent = false;
    private volatile boolean closed = false;

    private final Runnable emit = new Runnable() {
        @Override
        public void run() {
            if (sent || closed) return;
            SessionDescription d = pc.getLocalDescription();
            if (d == null) return;
            sent = true;
            cb.sdp(d.description);
        }
    };

    Peer(Cb cb) {
        this.cb = cb;
        pc = Rtc.factory.createPeerConnection(Rtc.config(), new Rtc.Pc() {
            @Override
            public void onIceConnectionChange(final PeerConnection.IceConnectionState s) {
                post(new Runnable() {
                    @Override
                    public void run() {
                        Peer.this.cb.state(s.name());
                    }
                });
            }

            @Override
            public void onIceGatheringChange(PeerConnection.IceGatheringState g) {
                if (g == PeerConnection.IceGatheringState.COMPLETE) post(emit);
            }

            @Override
            public void onDataChannel(DataChannel d) {
                attach(d);
            }

            @Override
            public void onTrack(RtpTransceiver t) {
                try {
                    MediaStreamTrack tr = t.getReceiver().track();
                    if (tr instanceof VideoTrack) {
                        final VideoTrack vt = (VideoTrack) tr;
                        post(new Runnable() {
                            @Override
                            public void run() {
                                Peer.this.cb.video(vt);
                            }
                        });
                    }
                } catch (Exception ignored) {
                }
            }
        });
    }

    private void post(Runnable r) {
        h.post(new Runnable() {
            @Override
            public void run() {
                if (!closed) r2(r);
            }
        });
    }

    private static void r2(Runnable r) {
        r.run();
    }

    private void err(final String e) {
        post(new Runnable() {
            @Override
            public void run() {
                cb.state("ERROR " + e);
            }
        });
    }

    private void attach(final DataChannel d) {
        dc = d;
        d.registerObserver(new Rtc.Dc() {
            @Override
            public void onMessage(DataChannel.Buffer b) {
                final String t = Rtc.text(b);
                post(new Runnable() {
                    @Override
                    public void run() {
                        cb.data(t);
                    }
                });
            }

            @Override
            public void onStateChange() {
                final String s = "DC_" + d.state().name();
                post(new Runnable() {
                    @Override
                    public void run() {
                        cb.state(s);
                    }
                });
            }
        });
    }

    private void localAndWait(SessionDescription d) {
        pc.setLocalDescription(new Rtc.Sdp() {
            @Override
            public void onSetSuccess() {
                h.postDelayed(emit, 6000);
            }

            @Override
            public void onSetFailure(String e) {
                err("setLocal " + e);
            }
        }, d);
    }

    void offer() {
        dc = pc.createDataChannel("d", new DataChannel.Init());
        attach(dc);
        pc.createOffer(new Rtc.Sdp() {
            @Override
            public void onCreateSuccess(SessionDescription d) {
                localAndWait(d);
            }

            @Override
            public void onCreateFailure(String e) {
                err("offer " + e);
            }
        }, new MediaConstraints());
    }

    void answer(String offerSdp) {
        pc.setRemoteDescription(new Rtc.Sdp() {
            @Override
            public void onSetSuccess() {
                pc.createAnswer(new Rtc.Sdp() {
                    @Override
                    public void onCreateSuccess(SessionDescription d) {
                        localAndWait(d);
                    }

                    @Override
                    public void onCreateFailure(String e) {
                        err("answer " + e);
                    }
                }, new MediaConstraints());
            }

            @Override
            public void onSetFailure(String e) {
                err("setRemote " + e);
            }
        }, new SessionDescription(SessionDescription.Type.OFFER, offerSdp));
    }

    void accept(String answerSdp) {
        pc.setRemoteDescription(new Rtc.Sdp() {
            @Override
            public void onSetFailure(String e) {
                err("setRemote " + e);
            }
        }, new SessionDescription(SessionDescription.Type.ANSWER, answerSdp));
    }

    void send(String s) {
        Rtc.sendText(dc, s);
    }

    void close() {
        closed = true;
        h.removeCallbacksAndMessages(null);
        try {
            if (dc != null) {
                dc.close();
                dc.dispose();
            }
        } catch (Exception ignored) {
        }
        try {
            pc.close();
            pc.dispose();
        } catch (Exception ignored) {
        }
    }
}
