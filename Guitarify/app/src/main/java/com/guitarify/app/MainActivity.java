package com.guitarify.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.media.MediaPlayer;
import android.media.SoundPool;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.*;
import java.io.IOException;

public class MainActivity extends Activity {
    private static final int PICK_SONG=101;
    private MediaPlayer songPlayer;
    private SoundPool guitarSounds;
    private final int[] sounds=new int[6];
    private TextView songStatus;
    private String mode="Acoustic";
    private final String[] names={"E","A","D","G","B","e"};
    private final String[] files={"e2.wav","a2.wav","d3.wav","g3.wav","b3.wav","e4.wav"};

    public void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,WindowManager.LayoutParams.FLAG_FULLSCREEN);
        guitarSounds=new SoundPool.Builder().setMaxStreams(8).build();
        for(int i=0;i<files.length;i++) {
            try { sounds[i]=guitarSounds.load(getAssets().openFd("sounds/"+files[i]),1); }
            catch(IOException ignored) {}
        }
        home();
    }
    private int dp(int x){return (int)(x*getResources().getDisplayMetrics().density+.5f);}
    private TextView label(String s,int size,int color){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setGravity(Gravity.CENTER);return t;
    }
    private Button button(String s){
        Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(Color.WHITE);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff1677a0));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(54));p.setMargins(0,dp(6),0,dp(6));b.setLayoutParams(p);return b;
    }
    private LinearLayout page(){
        LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setGravity(Gravity.CENTER_HORIZONTAL);
        l.setPadding(dp(20),dp(20),dp(20),dp(20));l.setBackgroundColor(0xff080d18);return l;
    }
    private void home(){
        LinearLayout p=page();p.setGravity(Gravity.CENTER);
        p.addView(label("GUITARIFY",32,Color.WHITE));
        p.addView(label("Play • Listen • Create",15,0xffd9f3ff));
        Button play=button("🎸 Play Guitar"),add=button("♫ Add Song"),settings=button("Settings");
        p.addView(play);p.addView(add);p.addView(settings);
        songStatus=label("No song selected",13,Color.WHITE);p.addView(songStatus);
        play.setOnClickListener(v->guitar());add.setOnClickListener(v->pickSong());settings.setOnClickListener(v->settings());
        setContentView(p);
    }
    private void guitar(){
        LinearLayout p=page();p.addView(label("PLAY GUITAR",26,Color.WHITE));
        TextView m=label("Sound: "+mode,16,0xffbdebff);p.addView(m);
        Button change=button("Switch Acoustic / Electric");p.addView(change);
        change.setOnClickListener(v->{mode=mode.equals("Acoustic")?"Electric":"Acoustic";m.setText("Sound: "+mode);});
        p.addView(label("Touch a string to play",14,Color.LTGRAY));
        for(int i=0;i<6;i++){final int n=i;Button s=button(names[i]+"   ━━━━━━━━━━━━━━━━━━━");s.setTextSize(20);p.addView(s);
            s.setOnClickListener(v->{if(sounds[n]!=0)guitarSounds.play(sounds[n],1,1,1,0,1);});}
        Button back=button("Back to Home");p.addView(back);back.setOnClickListener(v->home());setContentView(p);
    }
    private void pickSong(){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("audio/*");startActivityForResult(i,PICK_SONG);
    }
    protected void onActivityResult(int req,int res,Intent data){
        super.onActivityResult(req,res,data);
        if(req==PICK_SONG&&res==RESULT_OK&&data!=null){
            try{
                if(songPlayer!=null)songPlayer.release();
                songPlayer=new MediaPlayer();songPlayer.setDataSource(this,data.getData());
                songPlayer.setOnPreparedListener(mp->{mp.start();if(songStatus!=null)songStatus.setText("Playing selected song");});
                songPlayer.prepareAsync();
            }catch(Exception e){Toast.makeText(this,"Could not open audio file",Toast.LENGTH_LONG).show();}
        }
    }
    private void settings(){
        new AlertDialog.Builder(this).setTitle("Settings").setItems(new String[]{"Privacy Policy","Privacy Settings","About App"},(d,n)->{
            String title=n==0?"Privacy Policy":n==1?"Privacy Settings":"About Guitarify";
            String msg=n==0?"Prototype: selected audio is played locally. No ads or server upload are included.":n==1?"No advertising or tracking controls are active in this prototype.":"Guitarify 1.0 — virtual guitar and local audio player.";
            new AlertDialog.Builder(this).setTitle(title).setMessage(msg).setPositiveButton("OK",null).show();
        }).setNegativeButton("Close",null).show();
    }
    protected void onDestroy(){if(songPlayer!=null)songPlayer.release();if(guitarSounds!=null)guitarSounds.release();super.onDestroy();}
}
