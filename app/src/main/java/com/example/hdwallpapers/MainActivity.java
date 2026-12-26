package com.example.hdwallpapers;

import android.app.*;
import android.app.WallpaperManager;
import android.content.*;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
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
    static final String TEST_INTERSTITIAL_ID="ca-app-pub-3940256099942544/1033173712";
    static final String TEST_APP_OPEN_ID="ca-app-pub-3940256099942544/9257395921";
    ConsentInformation consentInformation;
    boolean adsInitialized=false;
    static final boolean TEST_ADS=true;
    static final String TEST_BANNER_ID="ca-app-pub-3940256099942544/6300978111";
    HashSet<String> favourites=new HashSet<>();
    int purple=Color.rgb(182,108,255);
    class Wall { String cat,name,url; Wall(String c,String n){cat=c;name=n;url=null;} Wall(String c,String n,String u){cat=c;name=n;url=u;} }
    @Override public void onCreate(Bundle b){super.onCreate(b);
        getWindow().setStatusBarColor(Color.rgb(8,8,18)); getWindow().setNavigationBarColor(Color.rgb(8,8,18));
        favourites=new HashSet<>(getPreferences(0).getStringSet("favs",new HashSet<String>()));
        try { for(String f:getAssets().list("wallpapers")) if(f.endsWith(".jpg")) {
            String n=f.substring(0,f.length()-4);
            String c=n.startsWith("misty")||n.startsWith("green")||n.startsWith("sunset")?"Nature":
              n.startsWith("neon_sports")||n.startsWith("night_road")||n.startsWith("red_speed")?"Cars":
              n.startsWith("wolf")||n.startsWith("tiger")||n.startsWith("butterfly")?"Animals":
              n.startsWith("sakura")||n.startsWith("samurai")||n.startsWith("dream")?"Anime":
              n.startsWith("fluid")||n.startsWith("purple")||n.startsWith("neon_orbit")?"Abstract":"Space";
            all.add(new Wall(c,n));
        }}catch(Exception ignored){}
        build();
        fetchOnlineWallpapers();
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
            player.setOnPreparedListener(mp->{
                if(backgroundPlayer==mp&&activityResumed&&heroVideo!=null&&heroVideo.isAvailable()){
                    applyVideoCrop(mp.getVideoWidth(),mp.getVideoHeight());
                    try{mp.start();}catch(IllegalStateException ignored){stopHeroVideo();}
                }else if(backgroundPlayer==mp){stopHeroVideo();}
            });
            player.setOnErrorListener((mp,what,extra)->{if(backgroundPlayer==mp)stopHeroVideo();return true;});
            player.prepareAsync();
        }catch(Exception e){stopHeroVideo();}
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
        TextView brandSub=text("STUDIO  •  4K COLLECTION",9,0xffa99acb);brandSub.setGravity(Gravity.LEFT);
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
        heart.setOnClickListener(v->{category="Favourites";favouritesOnly=true;render();maybeShowInterstitial();});
        base.addView(brand,new LinearLayout.LayoutParams(-1,dp(58)));
        TextView welcome=text("Make your screen feel like yours.",13,0xffc4bdd4);welcome.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams wl=new LinearLayout.LayoutParams(-1,dp(34));wl.topMargin=dp(8);base.addView(welcome,wl);
        TextView sub=text("MOTION BACKGROUND  •  SOUND OFF",9,0xffa99acb);sub.setGravity(Gravity.LEFT);base.addView(sub);
        TextView info=text("APP FEATURES  •  PRIVACY POLICY  •  AD SETTINGS",10,0xffd8b4fe);info.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);info.setPadding(0,dp(8),0,dp(4));base.addView(info);
        info.setOnClickListener(v->showSettings());
        search=new EditText(this);search.setSingleLine(true);search.setTextColor(-1);search.setHintTextColor(0xff888899);search.setHint("Search wallpapers...");search.setPadding(dp(14),0,dp(14),0);search.setBackground(bg(0xff191927,18));
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,dp(48));sp.setMargins(0,dp(14),0,dp(12));base.addView(search,sp);
        HorizontalScrollView hsv=new HorizontalScrollView(this);hsv.setHorizontalScrollBarEnabled(false);LinearLayout cats=new LinearLayout(this);
        String[] names={"All","Nature","Cars","Animals","Anime","Abstract","Space","Favourites"};
        for(String s:names){TextView chip=text(s,13,Color.WHITE);chip.setPadding(dp(15),dp(10),dp(15),dp(10));chip.setBackground(bg(0xff202033,22));LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-2,dp(40));cp.setMargins(0,0,dp(8),0);cats.addView(chip,cp);chip.setOnClickListener(v->{category=s;favouritesOnly=s.equals("Favourites");render();maybeShowInterstitial();});}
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
    void showSettings(){
        String[] items={"Privacy Policy","Ad Privacy & Consent","App Features","Ads Information","Ad-free Option","About App"};
        new AlertDialog.Builder(this).setTitle("Settings")
            .setItems(items,(dialog,which)->{
                maybeShowInterstitial();
                if(which==0){
                    showPrivacyPolicy();
                }else if(which==1){
                    showAdPrivacyOptions();
                }else if(which==2){
                    new AlertDialog.Builder(this).setTitle("App Features").setMessage(
                        "• Browse wallpapers by category\\n"+
                        "• Search and preview wallpapers\\n"+
                        "• Save favourite wallpapers on this device\\n"+
                        "• Download wallpapers to Gallery\\n"+
                        "• Set Home screen, Lock screen or Both\\n"+
                        "• Animated muted background video\\n"+
                        "• App remains usable if an ad is unavailable.")
                        .setPositiveButton("OK",null).show();
                }else if(which==3){
                    new AlertDialog.Builder(this).setTitle("Ads Information").setMessage(
                        "This build uses Google's official test ad units. Test ads do not generate earnings. Ads may include banner, interstitial and app-open formats. Ads depend on internet connection, consent status and ad availability. Wallpaper features remain available when ads fail to load.")
                        .setPositiveButton("OK",null).show();
                }else if(which==4){
                    new AlertDialog.Builder(this).setTitle("Ad-free Option").setMessage(
                        "An ad-free option is planned for a future update. No purchase or subscription is available in this version.")
                        .setPositiveButton("OK",null).show();
                }else{
                    String version="Unknown";
                    try{version=getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(Exception ignored){}
                    new AlertDialog.Builder(this).setTitle("About Wallpaper Studio")
                        .setMessage("Wallpaper Studio\\nVersion: "+version+"\\n\\nBrowse, preview, save and set wallpapers with a motion background.")
                        .setPositiveButton("OK",null).show();
                }
            }).show();
    }
    void showPrivacyPolicy(){
        new AlertDialog.Builder(this).setTitle("Privacy Policy")
            .setMessage("Last updated: 26 December 2026\\n\\n"+
                "Wallpaper Studio does not require an account. Favourites are stored locally on your device. When you choose Download, the selected wallpaper is saved to your Gallery. Wallpaper images are requested from the project's public GitHub repository, so your device connects to GitHub to retrieve them.\\n\\n"+
                "This version includes Google Mobile Ads and Google User Messaging Platform (UMP) SDKs. Google may process information such as IP address, app and device information, advertising identifiers, diagnostics and ad interactions to provide, measure and protect advertising services, subject to your consent choices and Google's policies. The app requests consent information before requesting ads and provides an Ad Privacy Settings entry point when required. This build uses Google's official test ad identifiers only; test ads are not live advertisements and do not generate earnings.\\n\\n"+
                "You can continue using wallpaper browsing, preview, download and setting features if an ad fails to load. The app does not offer an ad-free purchase in this version.\\n\\n"+
                "For details about Google's data practices, review Google’s Privacy Policy at https://policies.google.com/privacy. A public developer contact and hosted privacy-policy URL should be added before publishing on an app store.")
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
            bannerAd.setAdUnitId(TEST_BANNER_ID);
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
        InterstitialAd.load(this,TEST_INTERSTITIAL_ID,new AdRequest.Builder().build(),
            new InterstitialAdLoadCallback(){
                @Override public void onAdLoaded(InterstitialAd ad){interstitialAd=ad;}
                @Override public void onAdFailedToLoad(LoadAdError error){interstitialAd=null;}
            });
    }
    void maybeShowInterstitial(){
        previewsClosed++;
        long now=SystemClock.elapsedRealtime();
        // Show at a natural transition after every second wallpaper preview,
        // with a two-minute cooldown to avoid excessive interruptions.
        if(previewsClosed<2||now-lastInterstitialAt<120000L||interstitialAd==null)return;
        previewsClosed=0;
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
        AppOpenAd.load(this,TEST_APP_OPEN_ID,new AdRequest.Builder().build(),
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
        if(w.url!=null)return imageCache.get(w.name);
        try(InputStream in=getAssets().open("wallpapers/"+w.name+".jpg")){return BitmapFactory.decodeStream(in);}catch(Exception e){return null;}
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
    void fetchOnlineWallpapers(){
        new Thread(()->{
            HttpURLConnection conn=null;
            try{
                URL api=new URL("https://api.github.com/repos/prajapatidenish31-bit/HD-Wallpapers/contents");
                conn=(HttpURLConnection)api.openConnection();conn.setConnectTimeout(15000);conn.setReadTimeout(20000);
                conn.setRequestProperty("Accept","application/vnd.github+json");
                StringBuilder body=new StringBuilder();
                try(BufferedReader br=new BufferedReader(new InputStreamReader(conn.getInputStream()))){String line;while((line=br.readLine())!=null)body.append(line);}
                JSONArray files=new JSONArray(body.toString());
                ArrayList<Wall> online=new ArrayList<>();
                for(int i=0;i<files.length();i++){
                    JSONObject file=files.getJSONObject(i);
                    String name=file.optString("name","");
                    if(!name.toLowerCase(Locale.ROOT).endsWith(".png"))continue;
                    String url=file.optString("download_url","");
                    if(url.isEmpty())continue;
                    String title=name.substring(0,name.length()-4);
                    online.add(new Wall(categoryFor(title),title,url));
                }
                mainHandler.post(()->{
                    for(Wall w:online){
                        boolean exists=false;for(Wall old:all)if(old.name.equals(w.name)){exists=true;break;}
                        if(!exists)all.add(w);
                    }
                    render();
                });
            }catch(Exception e){mainHandler.post(()->Toast.makeText(this,"Online wallpapers could not load. Check internet.",Toast.LENGTH_LONG).show());}
            finally{if(conn!=null)conn.disconnect();}
        }).start();
    }
    void loadRemote(Wall w,ImageView target){
        if(w.url==null||imageCache.containsKey(w.name))return;
        target.setTag(w.name);
        imagePool.execute(()->{
            HttpURLConnection c=null;Bitmap bmp=null;
            try{
                c=(HttpURLConnection)new URL(w.url).openConnection();c.setConnectTimeout(15000);c.setReadTimeout(20000);
                try(InputStream in=c.getInputStream()){bmp=BitmapFactory.decodeStream(in);}
            }catch(Exception ignored){}finally{if(c!=null)c.disconnect();}
            if(bmp!=null){
                imageCache.put(w.name,bmp);Bitmap ready=bmp;
                mainHandler.post(()->{if(w.name.equals(target.getTag()))target.setImageBitmap(ready);});
            }
        });
    }
    void render(){
        if(grid==null)return;grid.removeAllViews();
        ArrayList<Wall> shown=new ArrayList<>();String q=search.getText().toString().toLowerCase(Locale.ROOT);
        for(Wall w:all) if((category.equals("All")||favouritesOnly||w.cat.equals(category))&&(!favouritesOnly||favourites.contains(w.name))&&w.name.replace('_',' ').contains(q))shown.add(w);
        for(int i=0;i<shown.size();i+=2){LinearLayout row=new LinearLayout(this);row.setOrientation(0);grid.addView(row);
            for(int j=i;j<Math.min(i+2,shown.size());j++){Wall w=shown.get(j);
                FrameLayout tile=new FrameLayout(this);tile.setBackground(bg(0xff242438,16));tile.setClipToOutline(true);
                ImageView iv=new ImageView(this);iv.setScaleType(ImageView.ScaleType.CENTER_CROP);Bitmap cached=load(w);if(cached!=null)iv.setImageBitmap(cached);else if(w.url!=null)loadRemote(w,iv);tile.addView(iv,new FrameLayout.LayoutParams(-1,-1));
                TextView name=text(w.name.replace('_',' ').toUpperCase(Locale.ROOT),10,Color.WHITE);name.setTypeface(null,1);name.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);name.setPadding(dp(10),0,dp(8),0);name.setBackground(bg(0xaa090914,10));
                FrameLayout.LayoutParams label=new FrameLayout.LayoutParams(-1,dp(34),Gravity.BOTTOM);label.setMargins(dp(7),0,dp(7),dp(7));tile.addView(name,label);
                LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(0,dp(218),1);ip.setMargins(0,0,dp(8),dp(10));row.addView(tile,ip);tile.setOnClickListener(v->preview(w));}
        }
        if(shown.isEmpty()){TextView empty=text("No wallpapers found",15,0xffaaaaaa);grid.addView(empty,new LinearLayout.LayoutParams(-1,dp(100)));}
    }
    void preview(Wall w){
        Bitmap bmp=load(w);if(bmp==null)return;
        Dialog d=new Dialog(this,android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(dp(16),dp(24),dp(16),dp(18));l.setBackgroundColor(0xff080812);
        ImageView image=new ImageView(this);image.setImageBitmap(bmp);image.setScaleType(ImageView.ScaleType.CENTER_CROP);l.addView(image,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout actions=new LinearLayout(this);actions.setOrientation(0);
        Button fav=button(favourites.contains(w.name)?"♥ Saved":"♡ Favourite");fav.setOnClickListener(v->{if(favourites.contains(w.name))favourites.remove(w.name);else favourites.add(w.name);getPreferences(0).edit().putStringSet("favs",new HashSet<>(favourites)).apply();fav.setText(favourites.contains(w.name)?"♥ Saved":"♡ Favourite");});
        Button save=button("Download");save.setOnClickListener(v->saveImage(w,bmp));
        Button set=button("Set wallpaper");set.setOnClickListener(v->setWallpaper(w,bmp,d));
        actions.addView(fav,new LinearLayout.LayoutParams(0,dp(52),1));actions.addView(save,new LinearLayout.LayoutParams(0,dp(52),1));actions.addView(set,new LinearLayout.LayoutParams(0,dp(52),1));l.addView(actions);
        // Count meaningful feature opens and show an interstitial after
        // two opens, subject to the two-minute cooldown and ad availability.
        maybeShowInterstitial();
        d.setContentView(l);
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