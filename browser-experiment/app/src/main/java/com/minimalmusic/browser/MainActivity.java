package com.minimalmusic.browser;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.util.Log;
import org.mozilla.geckoview.*;
import java.util.List;

public final class MainActivity extends Activity {
    static final String HOME="https://music.youtube.com/";
    private static GeckoRuntime runtime;
    private static GeckoSession session;
    private static org.mozilla.geckoview.MediaSession activeMedia;
    private static boolean visible, canGoBack, playing;
    private static String title="Minimal Music", artist="YouTube Music";
    private static long duration, position;
    private GeckoView view;
    private static boolean allowed(String url) {
        Uri u=Uri.parse(url);
        return "https".equals(u.getScheme()) && ("music.youtube.com".equals(u.getHost()) || "accounts.google.com".equals(u.getHost()));
    }
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        Context app=getApplicationContext();
        if (runtime==null) {
            ContentBlocking.Settings cb=new ContentBlocking.Settings.Builder()
                .antiTracking(ContentBlocking.AntiTracking.DEFAULT).build();
            runtime=GeckoRuntime.create(app,new GeckoRuntimeSettings.Builder()
                .contentBlocking(cb).remoteDebuggingEnabled(false).build());
        }
        if (session==null || !session.isOpen()) {
            session=new GeckoSession(new GeckoSessionSettings.Builder()
                .useTrackingProtection(true)
                .suspendMediaWhenInactive(false)
                .build());
            session.setNavigationDelegate(new GeckoSession.NavigationDelegate() {
                @Override public GeckoResult<AllowOrDeny> onLoadRequest(GeckoSession s, LoadRequest r) {
                    return GeckoResult.fromValue(allowed(r.uri) ? AllowOrDeny.ALLOW : AllowOrDeny.DENY);
                }
                @Override public void onCanGoBack(GeckoSession s, boolean can) { canGoBack=can; }
                @Override public void onLocationChange(GeckoSession s, String uri, List<GeckoSession.PermissionDelegate.ContentPermission> permissions, Boolean userGesture) {
                    if(uri!=null && "music.youtube.com".equals(Uri.parse(uri).getHost())) app.getSharedPreferences("player",0).edit().putString("last",uri).apply();
                }
            });
            session.setMediaSessionDelegate(new org.mozilla.geckoview.MediaSession.Delegate() {
                @Override public void onActivated(GeckoSession s, org.mozilla.geckoview.MediaSession media){activeMedia=media;}
                @Override public void onDeactivated(GeckoSession s, org.mozilla.geckoview.MediaSession media){if(activeMedia==media){activeMedia=null;playing=false;update(app);}}
                @Override public void onPlay(GeckoSession s, org.mozilla.geckoview.MediaSession media){activeMedia=media;playing=true;update(app);}
                @Override public void onPause(GeckoSession s, org.mozilla.geckoview.MediaSession media){playing=false;update(app);}
                @Override public void onStop(GeckoSession s, org.mozilla.geckoview.MediaSession media){playing=false;update(app);}
                @Override public void onMetadata(GeckoSession s,org.mozilla.geckoview.MediaSession media,org.mozilla.geckoview.MediaSession.Metadata data){
                    title=data.title==null?"Minimal Music":data.title; artist=data.artist==null?"YouTube Music":data.artist; update(app);
                }
                @Override public void onPositionState(GeckoSession s,org.mozilla.geckoview.MediaSession media,org.mozilla.geckoview.MediaSession.PositionState data){
                    duration=Double.isFinite(data.duration)?(long)(data.duration*1000):0;
                    position=Double.isFinite(data.position)?(long)(data.position*1000):0;
                    update(app);
                }
            });
            session.open(runtime);
            String last=app.getSharedPreferences("player",0).getString("last",HOME);
            session.loadUri(last!=null && allowed(last)?last:HOME);
        }
        view=new GeckoView(this);
        view.setSession(session);
        setContentView(view);
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},100);
    }
    @Override protected void onStart(){super.onStart();visible=true;update(getApplicationContext());}
    @Override protected void onStop(){visible=false;super.onStop();}
    @Override protected void onDestroy(){if(view!=null)view.releaseSession();super.onDestroy();}
    @Override public void onBackPressed(){if(canGoBack&&session!=null)session.goBack();else moveTaskToBack(true);}
    static void command(String cmd){
        if(activeMedia==null)return;
        switch(cmd){case "play": activeMedia.play();break;case "pause":activeMedia.pause();break;case "next":activeMedia.nextTrack();break;case "previous":activeMedia.previousTrack();break;}
    }
    private static void update(Context app){
        Intent i=new Intent(app,PlaybackService.class).setAction("update")
            .putExtra("title",title).putExtra("artist",artist).putExtra("playing",playing)
            .putExtra("duration",duration).putExtra("position",position);
        if(PlaybackService.deliver(i)||!playing||!visible)return;
        try{app.startForegroundService(i);}catch(IllegalStateException|SecurityException ex){Log.w("MinimalMusic","Media service not started",ex);}
    }
}
