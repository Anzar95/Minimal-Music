package com.minimalmusic.browser;

import android.app.*;
import android.content.Intent;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.IBinder;

public final class PlaybackService extends Service {
    private static final String CHANNEL="music_browser";
    private static PlaybackService instance;
    private MediaSession session;
    private String title="Minimal Music",artist="YouTube Music";
    private boolean playing;
    private long duration,position;
    static boolean deliver(Intent i){if(instance==null)return false;instance.handle(i);return true;}
    @Override public void onCreate(){
        super.onCreate();
        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(CHANNEL,"Music playback",NotificationManager.IMPORTANCE_LOW));
        session=new MediaSession(this,"MinimalMusicBrowser");
        session.setCallback(new MediaSession.Callback(){
            @Override public void onPlay(){MainActivity.command("play");}
            @Override public void onPause(){MainActivity.command("pause");}
            @Override public void onSkipToNext(){MainActivity.command("next");}
            @Override public void onSkipToPrevious(){MainActivity.command("previous");}
        });
        session.setActive(true);
        publishState();
        startForeground(101,notification());
        instance=this;
    }
    @Override public int onStartCommand(Intent i,int flags,int id){if(i!=null)handle(i);return START_NOT_STICKY;}
    private void handle(Intent i){
        if("update".equals(i.getAction())){
            title=i.getStringExtra("title");artist=i.getStringExtra("artist");playing=i.getBooleanExtra("playing",false);
            duration=i.getLongExtra("duration",0);position=i.getLongExtra("position",0);
            publishState();getSystemService(NotificationManager.class).notify(101,notification());
        }else MainActivity.command(i.getAction()==null?"":i.getAction());
    }
    private void publishState(){
        session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST,artist).putLong(MediaMetadata.METADATA_KEY_DURATION,duration).build());
        session.setPlaybackState(new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE|
            PlaybackState.ACTION_PLAY_PAUSE|PlaybackState.ACTION_SKIP_TO_NEXT|PlaybackState.ACTION_SKIP_TO_PREVIOUS)
            .setState(playing?PlaybackState.STATE_PLAYING:PlaybackState.STATE_PAUSED,position,playing?1:0).build());
    }
    private PendingIntent action(String cmd){return PendingIntent.getService(this,cmd.hashCode(),new Intent(this,PlaybackService.class).setAction(cmd),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
    private Notification notification(){
        Intent intent=new Intent(this,MainActivity.class);
        return new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_media_play).setContentTitle(title)
            .setContentText(artist).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(PendingIntent.getActivity(this,0,intent,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE))
            .setOngoing(playing)
            .addAction(android.R.drawable.ic_media_previous,"Previous",action("previous"))
            .addAction(playing?android.R.drawable.ic_media_pause:android.R.drawable.ic_media_play,playing?"Pause":"Play",action(playing?"pause":"play"))
            .addAction(android.R.drawable.ic_media_next,"Next",action("next"))
            .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0,1,2)).build();
    }
    @Override public void onDestroy(){if(instance==this)instance=null;session.setActive(false);session.release();super.onDestroy();}
    @Override public IBinder onBind(Intent i){return null;}
}
