package com.denish.wallpaperstudio;

import android.app.*;
import android.app.WallpaperManager;
import android.content.*;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.ColorMatrix;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.graphics.SurfaceTexture;
import android.view.TextureView;
import android.view.Surface;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;
import com.google.android.gms.ads.*;
import com.google.android.gms.ads.AdSize;
import com.google.android.gms.ads.AdView;
import com.google.android.gms.ads.LoadAdError;
import com.google.android.gms.ads.FullScreenContentCallback;
import com.google.android.gms.ads.AdError;
import com.google.android.gms.ads.interstitial.InterstitialAd;
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback;
import com.google.android.gms.ads.appopen.AppOpenAd;
import com.google.android.gms.ads.appopen.AppOpenAd.AppOpenAdLoadCallback;
import com.google.android.ump.*;

public class MainActivity extends Activity {
    LinearLayout base, bar, grid, tabs;
    TextureView heroVideo;
    MediaPlayer backgroundPlayer;
    Surface videoSurface;
    boolean activityResumed=false;
    EditText search;
    String category="All";
    boolean favouritesOnly=false;
    ArrayList<Wall> all=new ArrayList<>();
    Map<String,Bitmap> imageCache=new ConcurrentHashMap<>();
    ExecutorService imagePool=Executors.newFixedThreadPool(4);
    Handler mainHandler=new Handler(Looper.getMainLooper());
    LinearLayout adContainer;
    ProgressBar adLoading;
    AdView bannerAd;
    InterstitialAd interstitialAd;
    AppOpenAd appOpenAd;
    boolean appOpenShowing=false;
    boolean appOpenPending=false;
    boolean hasShownAppOpen=false;
    boolean hasStartedOnce=false;
    boolean wasBackgrounded=false;
    int previewsClosed=0;
    long lastInterstitialAt=0L;
    long lastAppOpenAt=0L;
    static final String REAL_INTERSTITIAL_ID="ca-app-pub-8257091892649516/3918574296";
    static final String REAL_APP_OPEN_ID="ca-app-pub-8257091892649516/1802391898";
    ConsentInformation consentInformation;
    boolean adsInitialized=false;
    static final String REAL_BANNER_ID="ca-app-pub-8257091892649516/5945651039";
    HashSet<String> favourites=new HashSet<>();
    ArrayList<String> recent=new ArrayList<>();
    int purple=Color.rgb(182,108,255);
    class Wall { String cat,name,url; Wall(String c,String n){cat=c;name=n;url=null;} Wall(String c,String n,String u){cat=c;name=n;url=u;} }
    @Override public void onCreate(Bundle b){super.onCreate(b);
        getWindow().setStatusBarColor(Color.rgb(8,8,18)); getWindow().setNavigationBarColor(Color.rgb(8,8,18));
        favourites=new HashSet<>(getPreferences(0).getStringSet("favs",new HashSet<String>()));
        String recentSaved=getPreferences(0).getString("recent","");
        if(!recentSaved.isEmpty())recent.addAll(Arrays.asList(recentSaved.split(",")));
        addOriginalCollection();
        build();
        startConsentFlow();
    }
    @Override protected void onResume(){
        super.onResume();
        activityResumed=true;
        if(heroVideo!=null&&heroVideo.isAvailable()&&backgroundPlayer==null)startHeroVideo(heroVideo.getSurfaceTexture());
        if(hasStartedOnce){wasBackgrounded=true;appOpenPending=true;}
        hasStartedOnce=true;
        if(adsInitialized&&appOpenPending)showAppOpenAdIfReady();
    }
    @Override protected void onPause(){activityResumed=false;stopHeroVideo();super.onPause();}
    void startHeroVideo(SurfaceTexture texture){
        if(texture==null||!activityResumed||backgroundPlayer!=null)return;
        MediaPlayer player=null;
        try{
            player=new MediaPlayer();
            backgroundPlayer=player;
            android.content.res.AssetFileDescriptor afd=getResources().openRawResourceFd(R.raw.hero);
            try{player.setDataSource(afd.getFileDescriptor(),afd.getStartOffset(),afd.getLength());}finally{afd.close();}
            videoSurface=new Surface(texture);
            player.setSurface(videoSurface);
            player.setLooping(true);player.setVolume(0f,0f);
            player.setOnVideoSizeChangedListener((mp,width,height)->applyVideoCrop(width,height));
            player.setOnPreparedListener(mp->{
                if(backgroundPlayer==mp&&activityResumed&&heroVideo!=null&&heroVideo.isAvailable()){
                    applyVideoCrop(mp.getVideoWidth(),mp.getVideoHeight());
                    try{mp.start();}catch(IllegalStateException ignored){stopHeroVideo();}
                }else if(backgroundPlayer==mp){stopHeroVideo();}
            });
            player.setOnErrorListener((mp,what,extra)->{android.util.Log.e("WallpaperStudioVideo","Background video playback failed: "+what+"/"+extra);if(backgroundPlayer==mp)stopHeroVideo();return true;});
            player.prepareAsync();
        }catch(Exception e){android.util.Log.e("WallpaperStudioVideo","Unable to start background video",e);stopHeroVideo();}
    }
    void applyVideoCrop(int videoWidth,int videoHeight){
        if(heroVideo==null||videoWidth<=0||videoHeight<=0)return;
        int viewWidth=heroVideo.getWidth(),viewHeight=heroVideo.getHeight();
        if(viewWidth<=0||viewHeight<=0)return;
        float scale=Math.max((float)viewWidth/videoWidth,(float)viewHeight/videoHeight);
        float dx=(viewWidth-videoWidth*scale)/2f;
        float dy=(viewHeight-videoHeight*scale)/2f;
        Matrix matrix=new Matrix();
        matrix.setScale(scale,scale);
        matrix.postTranslate(dx,dy);
        heroVideo.setTransform(matrix);
    }
    void stopHeroVideo(){
        MediaPlayer old=backgroundPlayer;
        backgroundPlayer=null;
        if(old!=null){try{old.setOnPreparedListener(null);old.setOnErrorListener(null);old.reset();}catch(Exception ignored){}try{old.release();}catch(Exception ignored){}}
        if(videoSurface!=null){try{videoSurface.release();}catch(Exception ignored){}videoSurface=null;}
    }
    int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    TextView text(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setGravity(17);return t;}
    void build(){
        FrameLayout root=new FrameLayout(this);
        heroVideo=new TextureView(this);
        heroVideo.setOpaque(false);
        heroVideo.setSurfaceTextureListener(new TextureView.SurfaceTextureListener(){
            public void onSurfaceTextureAvailable(SurfaceTexture surface,int width,int height){startHeroVideo(surface);}
            public void onSurfaceTextureSizeChanged(SurfaceTexture surface,int width,int height){}
            public boolean onSurfaceTextureDestroyed(SurfaceTexture surface){stopHeroVideo();return true;}
            public void onSurfaceTextureUpdated(SurfaceTexture surface){}
        });
        root.addView(heroVideo,new FrameLayout.LayoutParams(-1,-1));
        View shade=new View(this);shade.setBackgroundColor(0x99080812);
        root.addView(shade,new FrameLayout.LayoutParams(-1,-1));
        base=new LinearLayout(this);base.setOrientation(1);base.setPadding(dp(16),dp(12),dp(16),0);
        base.setBackgroundColor(Color.TRANSPARENT);
        root.addView(base,new FrameLayout.LayoutParams(-1,-1));
        setContentView(root);

        LinearLayout brand=new LinearLayout(this);brand.setGravity(Gravity.CENTER_VERTICAL);brand.setOrientation(0);
        TextView mark=text("✦",28,Color.WHITE);mark.setTypeface(null,1);mark.setBackground(bg(0xff8b5cf6,16));
        brand.addView(mark,new LinearLayout.LayoutParams(dp(52),dp(52)));
        LinearLayout brandWords=new LinearLayout(this);brandWords.setOrientation(1);brandWords.setPadding(dp(12),0,0,0);
        TextView title=text("WALLPAPER",19,Color.WHITE);title.setTypeface(null,1);title.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);
        TextView brandSub=text("ORIGINAL ART  •  WALLPAPER LAB",9,0xffa99acb);brandSub.setGravity(Gravity.LEFT);
        brandWords.addView(title);brandWords.addView(brandSub);brand.addView(brandWords,new LinearLayout.LayoutParams(0,-2,1));
        TextView settings=text("⚙",24,Color.WHITE);settings.setBackground(bg(0xff211b32,16));
        LinearLayout.LayoutParams setIconParams=new LinearLayout.LayoutParams(dp(46),dp(46));
        setIconParams.setMargins(0,0,dp(8),0);
        brand.addView(settings,setIconParams);
        settings.setContentDescription("Settings");
        settings.setOnClickListener(v->showSettings());
        TextView heart=text("♡",27,0xffd8b4fe);heart.setBackground(bg(0xff211b32,16));
        brand.addView(heart,new LinearLayout.LayoutParams(dp(46),dp(46)));
        heart.setContentDescription("Favourites");
        heart.setOnClickListener(v->{category="Favourites";favouritesOnly=true;render();});
        base.addView(brand,new LinearLayout.LayoutParams(-1,dp(58)));
        TextView welcome=text("Make your screen feel like yours.",13,0xffc4bdd4);welcome.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams wl=new LinearLayout.LayoutParams(-1,dp(34));wl.topMargin=dp(8);base.addView(welcome,wl);
        TextView sub=text("75 WALLPAPERS • WORKS OFFLINE",9,0xffa99acb);sub.setGravity(Gravity.LEFT);base.addView(sub);
        TextView info=text("APP FEATURES  •  PRIVACY POLICY",10,0xffd8b4fe);info.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);info.setPadding(0,dp(8),0,dp(4));base.addView(info);
        info.setOnClickListener(v->showSettings());
        LinearLayout discovery=new LinearLayout(this);discovery.setOrientation(0);discovery.setGravity(Gravity.CENTER_VERTICAL);
        TextView surprise=text("✦ Surprise me",12,Color.WHITE);surprise.setGravity(Gravity.CENTER);surprise.setBackground(bg(0xff302344,18));
        TextView daily=text("☀ Wallpaper of the Day",12,Color.WHITE);daily.setGravity(Gravity.CENTER);daily.setBackground(bg(0xff302344,18));
        LinearLayout.LayoutParams discoveryItem=new LinearLayout.LayoutParams(0,dp(38),1);discoveryItem.setMargins(0,0,dp(8),0);
        discovery.addView(surprise,discoveryItem);LinearLayout.LayoutParams dailyItem=new LinearLayout.LayoutParams(0,dp(38),1);discovery.addView(daily,dailyItem);
        base.addView(discovery,new LinearLayout.LayoutParams(-1,dp(42)));
        surprise.setOnClickListener(v->openRandomWallpaper());
        daily.setOnClickListener(v->openWallpaperOfTheDay());
        search=new EditText(this);search.setSingleLine(true);search.setTextColor(-1);search.setHintTextColor(0xff888899);search.setHint("Search wallpapers...");search.setPadding(dp(14),0,dp(14),0);search.setBackground(bg(0xff191927,18));
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,dp(48));sp.setMargins(0,dp(14),0,dp(12));base.addView(search,sp);
        HorizontalScrollView hsv=new HorizontalScrollView(this);hsv.setHorizontalScrollBarEnabled(false);LinearLayout cats=new LinearLayout(this);
        String[] names={"All","Nature","Cars","Animals","Space","Abstract","Scenic","Anime","Recently Viewed","Favourites"};
        for(String s:names){TextView chip=text(s,13,Color.WHITE);chip.setPadding(dp(15),dp(10),dp(15),dp(10));chip.setBackground(bg(0xff202033,22));LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-2,dp(40));cp.setMargins(0,0,dp(8),0);cats.addView(chip,cp);chip.setOnClickListener(v->{category=s;favouritesOnly=s.equals("Favourites");render();});}
        hsv.addView(cats);base.addView(hsv);
        ScrollView sv=new ScrollView(this);LinearLayout.LayoutParams vp=new LinearLayout.LayoutParams(-1,0,1);vp.topMargin=dp(14);base.addView(sv,vp);
        grid=new LinearLayout(this);grid.setOrientation(1);sv.addView(grid);
        adContainer=new LinearLayout(this);adContainer.setOrientation(1);adContainer.setGravity(Gravity.CENTER);
        adContainer.setPadding(0,dp(6),0,dp(6));adContainer.setBackgroundColor(0xff10101c);
        adLoading=new ProgressBar(this);adLoading.setIndeterminate(true);
        TextView adLabel=text("Ad loading…",10,0xffaaa0bd);
        adContainer.addView(adLoading,new LinearLayout.LayoutParams(dp(24),dp(24)));
        adContainer.addView(adLabel,new LinearLayout.LayoutParams(-1,dp(22)));
        base.addView(adContainer,new LinearLayout.LayoutParams(-1,dp(76)));
        search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){} public void onTextChanged(CharSequence s,int st,int before,int count){render();}public void afterTextChanged(android.text.Editable e){}});
        render();
    }
    void addOriginalCollection(){
        all.add(new Wall("Abstract","abstract_blue_pink_smoke"));
        all.add(new Wall("Abstract","abstract_golden_curves"));
        all.add(new Wall("Abstract","abstract_neon_controller"));
        all.add(new Wall("Abstract","abstract_neon_waves"));
        all.add(new Wall("Abstract","abstract_red_black_flow"));
        all.add(new Wall("Animals","animals_blue_butterfly"));
        all.add(new Wall("Animals","animals_kitten"));
        all.add(new Wall("Animals","animals_lion"));
        all.add(new Wall("Animals","animals_neon_butterfly"));
        all.add(new Wall("Anime","anime_original_city_silhouette"));
        all.add(new Wall("Space","astronaut"));
        all.add(new Wall("Nature","beach"));
        all.add(new Wall("Cars","bike"));
        all.add(new Wall("Animals","butterfly"));
        all.add(new Wall("Nature","cabin"));
        all.add(new Wall("Cars","car"));
        all.add(new Wall("Cars","cars_blue_sports_car"));
        all.add(new Wall("Cars","cars_red_black_supercar"));
        all.add(new Wall("Animals","cat"));
        all.add(new Wall("Scenic","city_dubai_night"));
        all.add(new Wall("Animals","eagle"));
        all.add(new Wall("Abstract","gaming_neon_controller"));
        all.add(new Wall("Anime","mask"));
        all.add(new Wall("Nature","nature_alpine_lake"));
        all.add(new Wall("Nature","nature_aurora"));
        all.add(new Wall("Nature","nature_dewy_green_leaves"));
        all.add(new Wall("Nature","nature_forest_waterfall"));
        all.add(new Wall("Nature","nature_golden_pier"));
        all.add(new Wall("Nature","nature_green_leaves"));
        all.add(new Wall("Nature","nature_lotus"));
        all.add(new Wall("Nature","nature_mountain_sunrise"));
        all.add(new Wall("Nature","nature_orange_moon_birds"));
        all.add(new Wall("Nature","nature_orange_moon_tree"));
        all.add(new Wall("Nature","nature_palm_sunset"));
        all.add(new Wall("Nature","nature_pink_lotus"));
        all.add(new Wall("Nature","nature_red_rose"));
        all.add(new Wall("Nature","nature_snow_mountain_cabin"));
        all.add(new Wall("Nature","nature_sunset_pier"));
        all.add(new Wall("Nature","nature_tropical_beach"));
        all.add(new Wall("Space","space_moon_ocean"));
        all.add(new Wall("Space","space_ringed_planet"));
        all.add(new Wall("Space","space_spiral_galaxy"));
        all.add(new Wall("Abstract","wallpaper_01"));
        all.add(new Wall("Abstract","wallpaper_02"));
        all.add(new Wall("Abstract","wallpaper_03"));
        all.add(new Wall("Abstract","wallpaper_04"));
        all.add(new Wall("Abstract","wallpaper_05"));
        all.add(new Wall("Abstract","wallpaper_06"));
        all.add(new Wall("Abstract","wallpaper_07"));
        all.add(new Wall("Abstract","wallpaper_08"));
        all.add(new Wall("Abstract","wallpaper_09"));
        all.add(new Wall("Abstract","wallpaper_10"));
        all.add(new Wall("Abstract","wallpaper_11"));
        all.add(new Wall("Abstract","wallpaper_12"));
        all.add(new Wall("Abstract","wallpaper_13"));
        all.add(new Wall("Abstract","wallpaper_14"));
        all.add(new Wall("Abstract","wallpaper_15"));
        all.add(new Wall("Abstract","wallpaper_16"));
        all.add(new Wall("Abstract","wallpaper_17"));
        all.add(new Wall("Abstract","wallpaper_18"));
        all.add(new Wall("Abstract","wallpaper_19"));
        all.add(new Wall("Abstract","wallpaper_20"));
        all.add(new Wall("Abstract","wallpaper_21"));
        all.add(new Wall("Abstract","wallpaper_22"));
        all.add(new Wall("Abstract","wallpaper_23"));
        all.add(new Wall("Abstract","wallpaper_24"));
        all.add(new Wall("Abstract","wallpaper_25"));
        all.add(new Wall("Abstract","wallpaper_26"));
        all.add(new Wall("Abstract","wallpaper_27"));
        all.add(new Wall("Abstract","wallpaper_28"));
        all.add(new Wall("Abstract","wallpaper_29"));
        all.add(new Wall("Abstract","wallpaper_30"));
        all.add(new Wall("Abstract","wallpaper_31"));
        all.add(new Wall("Abstract","wallpaper_32"));
        all.add(new Wall("Abstract","wallpaper_33"));
    }

    Bitmap createOriginalArtwork(Wall w){return createOriginalArtwork(w,480,854);}
    Bitmap createOriginalArtwork(Wall w,int outputWidth,int outputHeight){
        final int width=480,height=854;
        Bitmap bitmap=Bitmap.createBitmap(outputWidth,outputHeight,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(bitmap);c.scale((float)outputWidth/width,(float)outputHeight/height); Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        int seed=Math.abs(w.name.hashCode());
        int[][] palettes={
            {0xff071b2b,0xff155b68,0xff8bc7ad},
            {0xff090d20,0xff263d70,0xfff39b69},
            {0xff171329,0xff684b86,0xfff5b6a2},
            {0xff050b25,0xff243c7a,0xffb7a7ff},
            {0xff160d2b,0xff743d91,0xfff3a6d5},
            {0xff10202c,0xff426b79,0xffe7cda0}
        };
        int index=w.cat.equals("Nature")?0:w.cat.equals("Cars")?1:w.cat.equals("Animals")?2:w.cat.equals("Space")?3:w.cat.equals("Abstract")?4:5;
        int[] colors=palettes[index];
        p.setShader(new LinearGradient(0,0,width,height,colors[0],colors[1],Shader.TileMode.CLAMP));
        c.drawRect(0,0,width,height,p);p.setShader(null);
        Random random=new Random(seed);
        if(w.cat.equals("Space")||w.cat.equals("Abstract")){
            for(int i=0;i<95;i++){float x=random.nextInt(width),y=random.nextInt(height);p.setColor(0x99ffffff);p.setAlpha(80+random.nextInt(150));c.drawCircle(x,y,1+random.nextInt(3),p);}
        }
        if(w.cat.equals("Nature")||w.cat.equals("Scenic")){
            p.setColor(colors[2]);c.drawCircle(500,300,105,p);
            Path back=new Path();back.moveTo(0,760);back.lineTo(160,430);back.lineTo(300,700);back.lineTo(470,390);back.lineTo(720,760);back.close();
            p.setColor(0xff263d50);c.drawPath(back,p);
            Path front=new Path();front.moveTo(0,850);front.lineTo(170,620);front.lineTo(330,850);front.lineTo(520,570);front.lineTo(720,850);front.close();
            p.setColor(0xff102c3a);c.drawPath(front,p);
            p.setShader(new LinearGradient(0,850,0,height,0xff17465a,0xff071b2b,Shader.TileMode.CLAMP));
            c.drawRect(0,850,width,height,p);p.setShader(null);
            p.setColor(0x66ffffff);p.setStrokeWidth(3);
            for(int i=0;i<9;i++){float y=900+i*38;c.drawLine(80+i*12,y,620-i*10,y+random.nextInt(16),p);}
            if(w.name.contains("palm")){p.setColor(0xff101d25);p.setStrokeWidth(22);c.drawLine(560,900,530,350,p);for(int i=0;i<7;i++)c.drawLine(530,380,360+i*55,280+Math.abs(3-i)*25,p);}
            if(w.name.contains("lotus")){p.setColor(0xfff1a8ce);for(int i=0;i<8;i++){c.save();c.rotate(i*45,360,900);c.drawOval(330,820,390,970,p);c.restore();}p.setColor(0xffffd66b);c.drawCircle(360,900,25,p);}
        }else if(w.cat.equals("Cars")){
            p.setColor(0xff111827);Path road=new Path();road.moveTo(230,650);road.lineTo(490,650);road.lineTo(720,1280);road.lineTo(0,1280);road.close();c.drawPath(road,p);
            p.setColor(0xfff7c66b);p.setStrokeWidth(8);c.drawLine(360,720,360,1240,p);
            p.setColor(colors[2]);RectF body=new RectF(120,760,610,940);c.drawRoundRect(body,65,65,p);
            p.setColor(0xff101522);Path glass=new Path();glass.moveTo(220,760);glass.lineTo(300,650);glass.lineTo(490,650);glass.lineTo(560,760);glass.close();c.drawPath(glass,p);
            p.setColor(0xff080b12);c.drawCircle(230,940,58,p);c.drawCircle(500,940,58,p);
            p.setColor(0xffaab5c9);c.drawCircle(230,940,27,p);c.drawCircle(500,940,27,p);
            p.setColor(0x88ffffff);p.setStrokeWidth(5);c.drawLine(160,800,570,800,p);
        }else if(w.cat.equals("Animals")){
            p.setColor(0xff171322);c.drawCircle(360,750,210,p);
            p.setColor(colors[2]);Path head=new Path();head.moveTo(190,680);head.lineTo(210,450);head.lineTo(340,560);head.lineTo(390,560);head.lineTo(520,450);head.lineTo(540,680);head.quadTo(540,950,365,980);head.quadTo(190,950,190,680);head.close();c.drawPath(head,p);
            p.setColor(0xff171322);c.drawCircle(285,720,18,p);c.drawCircle(435,720,18,p);
            p.setColor(0xffffd8c2);c.drawCircle(360,820,25,p);
            if(w.name.contains("butterfly")){p.setColor(0xfff6a9df);c.drawOval(100,520,340,820,p);c.drawOval(380,520,620,820,p);p.setColor(0xff171322);c.drawRoundRect(345,560,375,850,15,15,p);}
        }else{
            p.setColor(colors[2]);c.drawCircle(490,430,w.cat.equals("Space")?145:185,p);
            p.setColor(0x66ffffff);p.setStrokeWidth(5);c.drawOval(210,340,680,540,p);
            if(w.cat.equals("Space")){p.setColor(0xffe6e6ff);c.drawCircle(180,760,65,p);p.setColor(0xff8d83ba);c.drawCircle(155,740,20,p);}
            else{p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(24);c.drawCircle(360,850,190,p);p.setStyle(Paint.Style.FILL);p.setColor(0x66ffffff);c.drawCircle(360,850,95,p);}
        }
        p.setShader(new LinearGradient(0,0,0,height,0x00000000,0xaa050510,Shader.TileMode.CLAMP));c.drawRect(0,0,width,height,p);p.setShader(null);
        return bitmap;
    }
    Bitmap tinted(Bitmap source,int mode){
        Bitmap out=Bitmap.createBitmap(source.getWidth(),source.getHeight(),Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(out);Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        ColorMatrix cm=new ColorMatrix();
        if(mode==1){cm.set(new float[]{1.08f,0,0,0,18,0,1.02f,0,0,8,0,0,0.88f,0,0,0,0,0,1,0});}
        else if(mode==2){cm.set(new float[]{0.86f,0,0,0,0,0,0.96f,0,0,8,0,0,1.16f,0,0,0,0,0,1,0});}
        else if(mode==3){cm.setSaturation(0);}
        else if(mode==4){cm.set(new float[]{1.02f,0,0,0,12,0,0.9f,0,0,0,0,0,1.15f,0,0,0,0,0,1,0});}
        paint.setColorFilter(new android.graphics.ColorMatrixColorFilter(cm));canvas.drawBitmap(source,0,0,paint);return out;
    }
    void openWallpaperStudio(Wall w,Bitmap original,ImageView previewImage,Bitmap[] chosen){
        String[] tools={"Colour mood","Add your own text"};
        new AlertDialog.Builder(this).setTitle("Wallpaper Studio")
            .setMessage("Personalize this design before saving or setting it.")
            .setItems(tools,(dialog,which)->{
                if(which==0){
                    String[] moods={"Original","Warm glow","Cool night","Black & white","Violet dream"};
                    new AlertDialog.Builder(this).setTitle("Choose a colour mood").setItems(moods,(d,mode)->{
                        Bitmap edited=mode==0?original:tinted(original,mode);
                        chosen[0]=edited;previewImage.setImageBitmap(edited);
                        Toast.makeText(this,moods[mode]+" applied",Toast.LENGTH_SHORT).show();
                    }).show();
                }else{
                    EditText input=new EditText(this);input.setSingleLine(true);input.setHint("Type your text");
                    new AlertDialog.Builder(this).setTitle("Add your own text").setView(input)
                        .setNegativeButton("Cancel",null)
                        .setPositiveButton("Apply",(d,whichButton)->{
                            String words=input.getText().toString().trim();
                            if(words.isEmpty())return;
                            Bitmap edited=chosen[0].copy(Bitmap.Config.ARGB_8888,true);
                            Canvas canvas=new Canvas(edited);Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
                            paint.setColor(Color.WHITE);paint.setTextAlign(Paint.Align.CENTER);
                            paint.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.BOLD));
                            float size=edited.getWidth()/15f;paint.setTextSize(size);
                            while(paint.measureText(words)>edited.getWidth()-48&&size>18){size-=2;paint.setTextSize(size);}
                            paint.setShadowLayer(7,2,3,Color.BLACK);
                            canvas.drawText(words,edited.getWidth()/2f,edited.getHeight()-64,paint);
                            chosen[0]=edited;previewImage.setImageBitmap(edited);
                        }).show();
                }
            }).show();
    }
    void showSettings(){
        String[] items={"Privacy Policy","Privacy Settings","App Features","About App","Wallpaper Credits"};
        new AlertDialog.Builder(this).setTitle("Settings")
            .setItems(items,(dialog,which)->{
                if(which==0){
                    showPrivacyPolicy();
                }else if(which==1){
                    showAdPrivacyOptions();
                }else if(which==2){
                    new AlertDialog.Builder(this).setTitle("App Features").setMessage(
                        "• Explore 75 bundled wallpaper designs\\n"+
                        "• Browse Nature, Cars, Animals, Space, Abstract, Scenic and Anime collections\\n"+
                        "• Search, preview and customize colour moods or add your own text\\n"+
                        "• Save favourite wallpapers and revisit recently viewed designs\\n"+
                        "• View image dimensions and download wallpapers to Gallery\\n"+
                        "• Set Home screen, Lock screen or Both\\n"+
                        "• Wallpaper collection is bundled inside the app and works offline\\n"+
                        "• Animated muted background video\\n"+
                        "• App remains usable if an ad is unavailable.")
                        .setPositiveButton("OK",null).show();
                }else if(which==3){
                    String version="Unknown";
                    try{version=getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(Exception ignored){}
                    new AlertDialog.Builder(this).setTitle("About Wallpaper Studio")
                        .setMessage("Wallpaper Studio\\nVersion: "+version+"\\n\\nThe wallpaper collection is being refreshed. Customize wallpapers, add your own text and revisit recent wallpapers.")
                        .setPositiveButton("OK",null).show();
                }else{
                    new AlertDialog.Builder(this).setTitle("Wallpaper Credits")
                        .setMessage("This release bundles 75 wallpaper image files. The motion-background video is a separate app asset. The publisher is responsible for confirming the usage and distribution rights for every bundled image.")
                        .setPositiveButton("OK",null).show();
                }
            }).show();
    }
    void showPrivacyPolicy(){
        TextView policy=text(
            "Last updated: 28 December 2026\\n\\n"+
            "Wallpaper Studio does not require an account. Favourites are stored locally on your device. When you choose Download, the selected wallpaper is saved to your Gallery. The app may bundle wallpaper image files that are available offline. Image sources and usage permissions should be documented by the publisher.\\n\\n"+
            "This version includes Google Mobile Ads and Google User Messaging Platform (UMP) SDKs. Google may process information such as IP address, app and device information, advertising identifiers, diagnostics and ad interactions to provide, measure and protect advertising services, subject to your consent choices and Google's policies. The app requests consent information before requesting ads and provides a Privacy Settings entry point when required.\\n\\n"+
            "You can continue using wallpaper browsing, preview, download and setting features if an ad fails to load. The app does not offer an ad-free purchase in this version.\\n\\n"+
            "Full policy: https://github.com/prajapatidenish31-bit/HD-Wallpapers/blob/main/docs/privacy-policy.html\\n"+
            "Google privacy policy: https://policies.google.com/privacy\\n"+
            "Support: https://github.com/prajapatidenish31-bit/HD-Wallpapers/issues",13,Color.WHITE);
        policy.setGravity(Gravity.LEFT);
        policy.setPadding(dp(20),dp(12),dp(20),dp(12));
        policy.setAutoLinkMask(android.text.util.Linkify.WEB_URLS);
        policy.setLinkTextColor(0xffc4a7ff);
        policy.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
        new AlertDialog.Builder(this).setTitle("Privacy Policy").setView(policy)
            .setPositiveButton("OK",null).show();
    }
    void startConsentFlow(){
        consentInformation=UserMessagingPlatform.getConsentInformation(this);
        ConsentRequestParameters params=new ConsentRequestParameters.Builder().build();
        consentInformation.requestConsentInfoUpdate(this,params,
            ()->UserMessagingPlatform.loadAndShowConsentFormIfRequired(this,formError->{
                updatePrivacyEntry();
                if(consentInformation.canRequestAds())initializeAds();
            }),
            requestError->{
                updatePrivacyEntry();
                if(consentInformation.canRequestAds())initializeAds();
            });
        if(consentInformation.canRequestAds())initializeAds();
    }
    void updatePrivacyEntry(){
        // The Ad Privacy Settings menu entry remains available; UMP displays a form only when required.
    }
    void showAdPrivacyOptions(){
        if(consentInformation==null){
            Toast.makeText(this,"Privacy settings are not ready yet.",Toast.LENGTH_SHORT).show();return;
        }
        if(consentInformation.getPrivacyOptionsRequirementStatus()==ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED){
            UserMessagingPlatform.showPrivacyOptionsForm(this,formError->{
                if(formError!=null)Toast.makeText(this,"Could not open privacy settings.",Toast.LENGTH_SHORT).show();
                if(consentInformation.canRequestAds())initializeAds();
            });
        }else{
            new AlertDialog.Builder(this).setTitle("Ad Privacy Settings")
                .setMessage("No additional privacy choices are currently required by the consent settings available for this app.")
                .setPositiveButton("OK",null).show();
        }
    }
    void initializeAds(){
        if(adsInitialized||!consentInformation.canRequestAds())return;
        adsInitialized=true;
        if(!hasShownAppOpen)appOpenPending=true;
        MobileAds.initialize(this,status->mainHandler.post(()->{
            loadBannerAd();
            loadInterstitialAd();
            loadAppOpenAd();
        }));
    }
    void loadBannerAd(){
        if(isFinishing()||adContainer==null)return;
        try{
            int widthDp=(int)(getResources().getDisplayMetrics().widthPixels/getResources().getDisplayMetrics().density)-32;
            AdSize size=AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(this,Math.max(1,widthDp));
            bannerAd=new AdView(this);
            bannerAd.setAdUnitId(REAL_BANNER_ID);
            bannerAd.setAdSize(size);
            bannerAd.setAdListener(new AdListener(){
                @Override public void onAdLoaded(){
                    adLoading.setVisibility(View.GONE);
                    adContainer.setVisibility(View.VISIBLE);
                }
                @Override public void onAdFailedToLoad(LoadAdError error){
                    adContainer.setVisibility(View.GONE);
                    if(bannerAd!=null){bannerAd.destroy();bannerAd=null;}
                }
            });
            adContainer.removeAllViews();
            adContainer.addView(adLoading,new LinearLayout.LayoutParams(dp(24),dp(24)));
            adLoading.setVisibility(View.VISIBLE);
            adContainer.addView(bannerAd,new LinearLayout.LayoutParams(-1,size.getHeightInPixels(this)));
            bannerAd.loadAd(new AdRequest.Builder().build());
        }catch(Exception e){
            adContainer.setVisibility(View.GONE);
            if(bannerAd!=null){bannerAd.destroy();bannerAd=null;}
        }
    }
    void loadInterstitialAd(){
        if(!consentInformation.canRequestAds())return;
        InterstitialAd.load(this,REAL_INTERSTITIAL_ID,new AdRequest.Builder().build(),
            new InterstitialAdLoadCallback(){
                @Override public void onAdLoaded(InterstitialAd ad){interstitialAd=ad;}
                @Override public void onAdFailedToLoad(LoadAdError error){interstitialAd=null;}
            });
    }
    void maybeShowInterstitial(){
        // Limit full-screen interruptions to one per three minutes.
        long now=SystemClock.elapsedRealtime();
        if(interstitialAd==null|| (lastInterstitialAt>0L&&now-lastInterstitialAt<180000L))return;
        lastInterstitialAt=now;
        InterstitialAd ad=interstitialAd;interstitialAd=null;
        ad.setFullScreenContentCallback(new FullScreenContentCallback(){
            @Override public void onAdDismissedFullScreenContent(){loadInterstitialAd();}
            @Override public void onAdFailedToShowFullScreenContent(AdError error){loadInterstitialAd();}
        });
        if(!isFinishing())ad.show(MainActivity.this);
    }
    void loadAppOpenAd(){
        if(!consentInformation.canRequestAds()||appOpenAd!=null)return;
        AppOpenAd.load(this,REAL_APP_OPEN_ID,new AdRequest.Builder().build(),
            new AppOpenAdLoadCallback(){
                @Override public void onAdLoaded(AppOpenAd ad){
                    appOpenAd=ad;
                    if(activityResumed&&appOpenPending)showAppOpenAdIfReady();
                }
                @Override public void onAdFailedToLoad(LoadAdError error){appOpenAd=null;}
            });
    }
    void showAppOpenAdIfReady(){
        long now=SystemClock.elapsedRealtime();
        if(!appOpenPending||appOpenShowing||isFinishing()||!activityResumed)return;
        if(lastAppOpenAt>0L&&now-lastAppOpenAt<300000L){
            appOpenPending=false;
            loadAppOpenAd();
            return;
        }
        if(appOpenAd==null){loadAppOpenAd();return;}
        AppOpenAd ad=appOpenAd;
        appOpenAd=null;
        appOpenShowing=true;
        appOpenPending=false;
        hasShownAppOpen=true;
        lastAppOpenAt=now;
        ad.setFullScreenContentCallback(new FullScreenContentCallback(){
            @Override public void onAdDismissedFullScreenContent(){appOpenShowing=false;loadAppOpenAd();}
            @Override public void onAdFailedToShowFullScreenContent(AdError error){appOpenShowing=false;loadAppOpenAd();}
        });
        ad.show(this);
    }
    @Override protected void onDestroy(){
        if(bannerAd!=null){bannerAd.destroy();bannerAd=null;}
        if(imagePool!=null)imagePool.shutdownNow();
        super.onDestroy();
    }
    Bitmap load(Wall w){
        Bitmap cached=imageCache.get(w.name);
        if(cached!=null)return cached;
        Bitmap loaded=null;
        try(InputStream in=getAssets().open("wallpapers/"+w.name+".jpg")){
            loaded=BitmapFactory.decodeStream(in);
        }catch(Exception ignored){}
        if(loaded==null)loaded=createOriginalArtwork(w,240,427);
        imageCache.put(w.name,loaded);
        return loaded;
    }
    Bitmap loadFull(Wall w){
        Bitmap loaded=null;
        try(InputStream in=getAssets().open("wallpapers/"+w.name+".jpg")){loaded=BitmapFactory.decodeStream(in);}catch(Exception ignored){}
        if(loaded==null)loaded=createOriginalArtwork(w,480,854);
        return loaded;
    }
    String categoryFor(String n){
        String x=n.toLowerCase(Locale.ROOT);
        if(x.contains("car")||x.contains("porsche")||x.contains("sports")||x.contains("vehicle"))return "Cars";
        if(x.contains("dog")||x.contains("cat")||x.contains("animal")||x.contains("chimp"))return "Animals";
        if(x.contains("nature")||x.contains("forest")||x.contains("flower")||x.contains("mountain"))return "Nature";
        if(x.contains("anime")||x.contains("sakura")||x.contains("samurai"))return "Anime";
        if(x.contains("space")||x.contains("galaxy")||x.contains("planet"))return "Space";
        return "Abstract";
    }
    void render(){
        if(grid==null)return;grid.removeAllViews();
        ArrayList<Wall> shown=new ArrayList<>();String q=search.getText().toString().toLowerCase(Locale.ROOT);
        for(Wall w:all){
            boolean categoryMatch=category.equals("All")||favouritesOnly||category.equals("Recently Viewed")||w.cat.equals(category);
            boolean specialMatch=(!favouritesOnly||favourites.contains(w.name))&&(!category.equals("Recently Viewed")||recent.contains(w.name));
            if(categoryMatch&&specialMatch&&w.name.replace('_',' ').contains(q))shown.add(w);
        }
        for(int i=0;i<shown.size();i+=2){LinearLayout row=new LinearLayout(this);row.setOrientation(0);grid.addView(row,new LinearLayout.LayoutParams(-1,-2));
            for(int j=i;j<Math.min(i+2,shown.size());j++){Wall w=shown.get(j);
                FrameLayout tile=new FrameLayout(this);tile.setBackground(bg(0xff242438,16));tile.setClipToOutline(true);
                ImageView iv=new ImageView(this);iv.setScaleType(ImageView.ScaleType.CENTER_CROP);Bitmap cached=load(w);if(cached!=null)iv.setImageBitmap(cached);tile.addView(iv,new FrameLayout.LayoutParams(-1,-1));
                TextView name=text(w.name.replace('_',' ').toUpperCase(Locale.ROOT),10,Color.WHITE);name.setTypeface(null,1);name.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);name.setPadding(dp(10),0,dp(8),0);name.setBackground(bg(0xaa090914,10));
                FrameLayout.LayoutParams label=new FrameLayout.LayoutParams(-1,dp(34),Gravity.BOTTOM);label.setMargins(dp(7),0,dp(7),dp(7));tile.addView(name,label);
                LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(0,dp(218),1);ip.setMargins(0,0,dp(8),dp(10));row.addView(tile,ip);tile.setOnClickListener(v->preview(w));}
        }
        if(shown.isEmpty()){TextView empty=text("No wallpapers found",15,0xffaaaaaa);grid.addView(empty,new LinearLayout.LayoutParams(-1,dp(100)));}
    }
    void openRandomWallpaper(){
        if(all.isEmpty())return;
        Wall chosen=all.get(new Random().nextInt(all.size()));
        category="All";favouritesOnly=false;search.setText("");
        preview(chosen);
    }
    void openWallpaperOfTheDay(){
        if(all.isEmpty())return;
        Calendar calendar=Calendar.getInstance();
        int day=calendar.get(Calendar.DAY_OF_YEAR);
        Wall chosen=all.get(day%all.size());
        category="All";favouritesOnly=false;search.setText("");
        preview(chosen);
    }
    void preview(Wall w){
        Bitmap bmp=loadFull(w);if(bmp==null)return;
        recent.remove(w.name);recent.add(0,w.name);while(recent.size()>10)recent.remove(recent.size()-1);
        getPreferences(0).edit().putString("recent",android.text.TextUtils.join(",",recent)).apply();
        Dialog d=new Dialog(this,android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(dp(16),dp(24),dp(16),dp(18));l.setBackgroundColor(0xff080812);
        TextView imageDetails=text(w.name.replace('_',' ')+"  •  "+w.cat+"  •  "+bmp.getWidth()+" × "+bmp.getHeight()+" px",11,0xffc4bdd4);
        imageDetails.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);
        l.addView(imageDetails,new LinearLayout.LayoutParams(-1,dp(34)));
        ImageView image=new ImageView(this);image.setImageBitmap(bmp);image.setScaleType(ImageView.ScaleType.CENTER_CROP);l.addView(image,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout actions=new LinearLayout(this);actions.setOrientation(0);
        Button fav=button(favourites.contains(w.name)?"♥ Saved":"♡ Favourite");fav.setOnClickListener(v->{if(favourites.contains(w.name))favourites.remove(w.name);else favourites.add(w.name);getPreferences(0).edit().putStringSet("favs",new HashSet<>(favourites)).apply();fav.setText(favourites.contains(w.name)?"♥ Saved":"♡ Favourite");});
        Button save=button("Download");save.setOnClickListener(v->saveImage(w,bmp));
        Button set=button("Set wallpaper");set.setOnClickListener(v->setWallpaper(w,bmp,d));
        actions.addView(fav,new LinearLayout.LayoutParams(0,dp(52),1));actions.addView(save,new LinearLayout.LayoutParams(0,dp(52),1));actions.addView(set,new LinearLayout.LayoutParams(0,dp(52),1));l.addView(actions);
        // Full-screen ads are limited by the global three-minute cooldown.
        Bitmap[] chosen={bmp};
        Button studio=button("Studio");studio.setOnClickListener(v->openWallpaperStudio(w,bmp,image,chosen));
        actions.addView(studio,new LinearLayout.LayoutParams(0,dp(52),1));
        fav.setOnClickListener(v->{if(favourites.contains(w.name))favourites.remove(w.name);else favourites.add(w.name);getPreferences(0).edit().putStringSet("favs",new HashSet<>(favourites)).apply();fav.setText(favourites.contains(w.name)?"♥ Saved":"♡ Favourite");});
        save.setOnClickListener(v->saveImage(w,chosen[0]));
        set.setOnClickListener(v->setWallpaper(w,chosen[0],d));
        d.setContentView(l);
        d.setOnDismissListener(dialog->{
            if(category.equals("Recently Viewed"))render();
            previewsClosed++;
            if(previewsClosed>=4){previewsClosed=0;maybeShowInterstitial();}
        });
        d.show();
    }
    Button button(String s){Button b=new Button(this);b.setText(s);b.setTextColor(-1);b.setTextSize(11);b.setBackground(bg(0xff29213e,14));return b;}
    void setWallpaper(Wall w,Bitmap bmp,Dialog d){
        String[] opts={"Home screen","Lock screen","Both"};
        new AlertDialog.Builder(this).setTitle("Set wallpaper").setItems(opts,(di,which)->{
            try{WallpaperManager wm=WallpaperManager.getInstance(this);if(Build.VERSION.SDK_INT>=24){int flag=which==0?WallpaperManager.FLAG_SYSTEM:which==1?WallpaperManager.FLAG_LOCK:WallpaperManager.FLAG_SYSTEM|WallpaperManager.FLAG_LOCK;wm.setBitmap(bmp,null,true,flag);}else wm.setBitmap(bmp);Toast.makeText(this,"Wallpaper set successfully",Toast.LENGTH_SHORT).show();d.dismiss();}
            catch(Exception e){Toast.makeText(this,"Could not set wallpaper: "+e.getMessage(),Toast.LENGTH_LONG).show();}
        }).show();
    }
    void saveImage(Wall w,Bitmap bmp){
        try{
            android.content.ContentValues values=new android.content.ContentValues();values.put(MediaStore.Images.Media.DISPLAY_NAME,w.name+".jpg");values.put(MediaStore.Images.Media.MIME_TYPE,"image/jpeg");
            if(Build.VERSION.SDK_INT>=29){values.put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/HD Wallpapers");}
            android.net.Uri uri=getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);
            if(uri!=null){try(OutputStream out=getContentResolver().openOutputStream(uri)){bmp.compress(Bitmap.CompressFormat.JPEG,95,out);}Toast.makeText(this,"Saved to Gallery",Toast.LENGTH_SHORT).show();}
        }catch(Exception e){Toast.makeText(this,"Save failed",Toast.LENGTH_SHORT).show();}
    }
}