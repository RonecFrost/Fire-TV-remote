package dev.ron.locremote;
import android.app.*;
import android.animation.*;
import android.graphics.*;
import android.view.animation.DecelerateInterpolator;
import android.os.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.drawable.*;
import android.net.wifi.WifiManager;
import android.view.*;
import android.widget.*;
import android.text.InputType;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.method.PasswordTransformationMethod;
import android.view.inputmethod.EditorInfo;
import java.util.*;
import java.util.concurrent.*;
public class MainActivity extends Activity {
 final Handler handler=new Handler(Looper.getMainLooper());
 final ExecutorService io=Executors.newSingleThreadExecutor();
 final int bg=0xff101010,panel=0xff222222,accent=0xffff7900,light=0xfff8f5f1;
 SharedPreferences prefs;TextView status,device;LinearLayout controls;Button connect;FireClient client,pending;
 boolean busy,paired,commandPending;
 KeyboardPanel activeKeyboard;
 Runnable vaultAfterAuth;
 static final int VAULT_AUTH=317;
 LinearLayout padPanel;
 FrameLayout movementArea;
 Wheel wheel;
 SeekBar movementSlider;
 TextView movementLabel;
 ValueAnimator layoutAnimator;
 float openFraction=0f;
 boolean settingSlider;
 int movementHeight,padHeight;
 TextView padSurface;
 Button modeButton,holdButton;
 FireClient holdTarget;
 boolean holdStarting,holdReleasing,holdUncertain;
 boolean padMode,padTouch,padMoved;
 int padPointer=-1,padSensitivity=75,padGesture=0;
 long padStartTime;
 float padLastX,padLastY,padDownX,padDownY,padX,padY;
 final Runnable padTick=new Runnable(){public void run(){
  if(!padTouch||!padMode||!paired||!hasWindowFocus()){stopPad();return;}
  pumpPad();
  handler.postDelayed(this,35);
 }};
 int stepProgress=11;
 static final int MAX_STEP_PROGRESS=131;
 static int stepMillis(int p){return p<=0?0:25+(Math.min(MAX_STEP_PROGRESS,p)-1)*5;}
 String stepText(){int ms=stepMillis(stepProgress);return ms==0?"Movement step: Single tap":"Movement step: "+ms+" ms";}
 int dp(float n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
 @Override public void onCreate(Bundle saved){
  super.onCreate(saved);prefs=getSharedPreferences("devices",MODE_PRIVATE);
  getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(bg);
  ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setClipToPadding(false);scroll.setVerticalScrollBarEnabled(false);
  LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(12),dp(8),dp(12),dp(8));
  root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xff191919,0xff101010,0xff080808}));
  scroll.addView(root);setContentView(scroll);
  LinearLayout header=row(root);
  ImageView brand=new ImageView(this);brand.setImageResource(R.drawable.remote_icon);brand.setScaleType(ImageView.ScaleType.FIT_CENTER);brand.setPadding(dp(2),dp(2),dp(6),dp(2));brand.setContentDescription("Local Fire Remote icon");header.addView(brand,new LinearLayout.LayoutParams(dp(48),dp(54)));
  LinearLayout titles=new LinearLayout(this);titles.setOrientation(1);header.addView(titles,new LinearLayout.LayoutParams(0,-2,1));
  TextView title=label("Local Fire Remote",23);title.setTypeface(Typeface.DEFAULT,Typeface.BOLD);titles.addView(title);
  device=label("No device selected",13);device.setTextColor(0xffbdbdbd);titles.addView(device);
  connect=button("⋮",false);connect.setTextSize(26);connect.setContentDescription("Device and power menu");
  header.addView(connect,new LinearLayout.LayoutParams(dp(45),dp(48)));connect.setOnClickListener(v->headerMenu());
  status=label("Choose your Fire TV",12);status.setMaxLines(2);status.setEllipsize(android.text.TextUtils.TruncateAt.END);status.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("Connection details").setMessage(status.getText()).setPositiveButton("OK",null).show());status.setTextColor(0xffb8b8b8);status.setPadding(dp(5),dp(2),dp(5),dp(5));root.addView(status);
  line(root);
  controls=new LinearLayout(this);controls.setOrientation(1);root.addView(controls);
  LinearLayout modeRow=row(controls);
  modeButton=button("Arrows  ▾",false);modeRow.addView(modeButton,weight(47));
  holdButton=button("Hold",false);modeRow.addView(holdButton,weight(47));
  holdButton.setOnClickListener(v->{v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);if(holdTarget==null)startHold();else releaseHold();});
  int oldMode=Math.max(0,Math.min(3,prefs.getInt("stepMode",1)));
  int[] migrated={0,11,49,131};
  stepProgress=Math.max(0,Math.min(MAX_STEP_PROGRESS,prefs.getInt("stepProgress",migrated[oldMode])));
  padSensitivity=Math.max(25,Math.min(200,prefs.getInt("padSensitivity",75)));
  float density=getResources().getDisplayMetrics().density;
  int screenH=Math.round(getResources().getDisplayMetrics().heightPixels/density);
  int screenW=Math.round(getResources().getDisplayMetrics().widthPixels/density);
  movementHeight=dp(Math.max(290,Math.min(470,screenH-396)));
  padHeight=dp(Math.max(105,Math.min(205,(int)(movementHeight/density*.40f))));
  movementArea=new FrameLayout(this);movementArea.setClipChildren(true);
  controls.addView(movementArea,new LinearLayout.LayoutParams(-1,movementHeight));
  wheel=new Wheel(this);movementArea.addView(wheel,new FrameLayout.LayoutParams(dp(200),dp(200),Gravity.TOP|Gravity.CENTER_HORIZONTAL));
  createTrackpad();
  movementArea.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(r-l!=or-ol||b-t!=ob-ot)applyMovementLayout(openFraction);});
  movementLabel=label("",14);movementLabel.setPadding(dp(6),dp(3),dp(6),0);controls.addView(movementLabel);
  movementSlider=new SeekBar(this);movementSlider.setProgressTintList(ColorStateList.valueOf(accent));movementSlider.setThumbTintList(ColorStateList.valueOf(0xffffad32));movementSlider.setProgressBackgroundTintList(ColorStateList.valueOf(0xff555555));
  controls.addView(movementSlider,new LinearLayout.LayoutParams(-1,dp(42)));
  movementSlider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onProgressChanged(SeekBar bar,int progress,boolean fromUser){
    if(settingSlider)return;
    if(padMode){padSensitivity=25+progress*5;if(fromUser)prefs.edit().putInt("padSensitivity",padSensitivity).apply();}
    else{stepProgress=progress;if(fromUser)prefs.edit().putInt("stepProgress",progress).apply();}
    updateMovementLabel();
   }
   public void onStartTrackingTouch(SeekBar bar){bar.getParent().requestDisallowInterceptTouchEvent(true);}
   public void onStopTrackingTouch(SeekBar bar){bar.getParent().requestDisallowInterceptTouchEvent(false);}
  });
  modeButton.setOnClickListener(v->setPadMode(!padMode));
  setPadMode(prefs.getBoolean("padMode",false),false);
  LinearLayout nav=row(controls);add(nav,"Back",false,()->command(c->c.key("back")));Button home=add(nav,"Home",true,()->goHome());
  home.setTooltipText("Return to Fire TV launcher. Hold for Quick Settings.");
  home.setOnLongClickListener(v->{v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);if(holdTarget!=null){releaseHold();return true;}command(c->c.homePress(1500));return true;});
  Button menu=add(nav,"Menu",false,()->command(c->c.key("menu")));menu.setTooltipText("Context menu — opens the navigation bar in Silk.");
  LinearLayout media=row(controls);add(media,"Rewind",false,()->command(c->c.scan("backward")));add(media,"Play / Pause",true,()->command(FireClient::play));add(media,"Forward",false,()->command(c->c.scan("forward")));
  LinearLayout volume=row(controls);
  Button quieter=add(volume,"Vol −",false,()->sendVolume("volume_down"));
  Button mute=add(volume,"Mute",false,()->sendVolume("mute"));
  Button louder=add(volume,"Vol +",false,()->sendVolume("volume_up"));
  quieter.setContentDescription("Decrease volume, experimental Wi-Fi command");
  mute.setContentDescription("Toggle mute, experimental Wi-Fi command");
  louder.setContentDescription("Increase volume, experimental Wi-Fi command");
  LinearLayout extra=row(controls);add(extra,"Keyboard",false,()->keyboard());
  line(root);
  String last=prefs.getString("last","");enableControls(false);if(!last.isEmpty())select(last);
 }
 void line(LinearLayout root){
  View line=new View(this);line.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,new int[]{0xff482000,0xffff8200,0xffffb347,0xff482000}));
  LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(2));p.setMargins(0,dp(5),0,dp(5));root.addView(line,p);
 }
 void sendVolume(String action){
  FireClient target=client;if(target==null||!paired||busy||commandPending||holdTarget!=null)return;
  commandPending=true;
  message("Sending volume command…");
  io.execute(()->{
   String response;
   try{target.volumeKey(action);response="Volume request accepted — check actual sound level";}
   catch(Exception ex){response="Volume: "+failure(ex);}
   final String feedback=response;
   runOnUiThread(()->{commandPending=false;if(client==target&&!isDestroyed())message(feedback);});
  });
 }
 void volumeHelp(){
  new AlertDialog.Builder(this).setTitle("Volume control")
   .setMessage("Vol −, Mute and Vol + send experimental Wi-Fi volume commands. A successful request does not prove the audio changed. Fire TV Stick HDMI audio may be fixed. TV volume normally needs compatible HDMI-CEC or infrared equipment control. Bluetooth audio can have separate volume adjustment on supported devices. No software gain or volume slider is emulated.")
   .setPositiveButton("OK",null).show();
 }
 void goHome(){
  if(client==null)return;
  final int method=prefs.getInt("homeMethod:"+client.ip,0);
  command(c->{if(method==1)c.key("home");else if(method==2)c.homePress(120);else if(method==3)c.launch("com.amazon.tv.leanbacklauncher");else c.homeLauncher();});
 }
 void homeOptions(){
  if(!paired||client==null){devices();return;}
  String key="homeMethod:"+client.ip;
  String[] methods={"Direct Fire TV launcher (default)","Standard Home key","Home key down/up","Alternate launcher (if installed)"};
  new AlertDialog.Builder(this).setTitle("Home button method").setSingleChoiceItems(methods,Math.max(0,Math.min(3,prefs.getInt(key,0))),(d,i)->{
   prefs.edit().putInt(key,i).apply();d.dismiss();message("Home method: "+methods[i]+". Tap Home to test.");
  }).setNegativeButton("Cancel",null).show();
 }
 void showDeviceInfo(){
  if(client==null||busy||commandPending)return;
  FireClient c=client;final String[] info={""};
  job("Reading device information…",()->info[0]=c.deviceInfo(),()->{message("Device information received");new AlertDialog.Builder(this).setTitle("Fire TV device information").setMessage(info[0]).setPositiveButton("OK",null).show();});
 }
 void headerMenu(){
  if(busy)return;
  if(holdTarget!=null){releaseHold();return;}
  new AlertDialog.Builder(this).setTitle("Local Fire Remote v0.10.1").setItems(new String[]{"Devices","Reconnect","Wake Fire TV","Toggle power","Home button method","Device information","Volume control help"},(d,i)->{if(i==0)devices();else if(!paired)devices();else if(i==1){FireClient c=client;job("Reconnecting…",c::reconnect,()->message("Connected"));}else if(i==2)wake();else if(i==3)confirmPower();else if(i==4)homeOptions();else if(i==5)showDeviceInfo();else volumeHelp();}).show();
 }
 TextView label(String s,int size){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(light);return t;}
 GradientDrawable gradient(int[] colors,int stroke,float radius){
  GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,colors);d.setCornerRadius(dp(radius));d.setStroke(dp(1),stroke);return d;
 }
 Drawable buttonSkin(boolean orange,boolean selected){
  int[] normal=orange?new int[]{0xffff8c17,0xffe95900,0xff9d3300}:new int[]{0xff414141,0xff252525,0xff161616};
  int[] press=orange?new int[]{0xff9c3300,0xffe65c00,0xffff9d23}:new int[]{0xff281b12,0xff61300d,0xffa54c09};
  StateListDrawable states=new StateListDrawable();
  states.addState(new int[]{-android.R.attr.state_enabled},gradient(new int[]{0xff353535,0xff202020},0xff444444,14));
  states.addState(new int[]{android.R.attr.state_pressed},gradient(press,0xffffbf55,14));
  states.addState(new int[]{},gradient(selected?press:normal,selected?0xffffaf35:orange?0xffff9c36:0xff545454,14));
  return states;
 }
 Button button(String s,boolean primary){
  Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextSize(14);b.setTextColor(light);b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
  b.setPadding(dp(4),0,dp(4),0);b.setMinHeight(0);b.setMinimumHeight(0);b.setMinWidth(0);b.setMinimumWidth(0);
  b.setBackground(buttonSkin(primary,false));b.setElevation(dp(3));
  StateListAnimator animation=new StateListAnimator();
  animation.addState(new int[]{android.R.attr.state_pressed},ObjectAnimator.ofFloat(b,"translationZ",-dp(2)).setDuration(65));
  animation.addState(new int[]{},ObjectAnimator.ofFloat(b,"translationZ",0f).setDuration(110));
  b.setStateListAnimator(animation);
  return b;
 }
 LinearLayout row(LinearLayout p){LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER_VERTICAL);p.addView(r,new LinearLayout.LayoutParams(-1,-2));return r;}
 LinearLayout.LayoutParams weight(int h){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(h),1);p.setMargins(dp(4),dp(4),dp(4),dp(4));return p;}
 Button add(LinearLayout r,String s,boolean p,Runnable task){Button b=button(s,true);r.addView(b,weight(52));b.setOnClickListener(v->{v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);if(holdTarget!=null){releaseHold();return;}task.run();});return b;}
 void enableControls(boolean on){paired=on;controls.setAlpha(on?1f:.55f);enable(controls,on);}
 void enable(View v,boolean on){v.setEnabled(on);if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)enable(g.getChildAt(i),on);}}
 void message(String s){status.setText(s);status.setTextColor(s.startsWith("Connected")||s.startsWith("PIN accepted")?0xff88ce88:s.contains("failed")||s.contains("not confirmed")?0xffffa34c:0xffbdbdbd);}
 String failure(Exception e){if(e instanceof FireClient.HttpError){int c=((FireClient.HttpError)e).code;if(c==401||c==403)return "Pairing rejected — re-pair in Devices";}if(e instanceof java.net.SocketTimeoutException||e instanceof java.net.ConnectException)return "TV unreachable — check Wi-Fi";return e.getMessage()==null?e.getClass().getSimpleName():e.getMessage();}
 interface Work{void run()throws Exception;}
 void job(String s,Work w,Runnable success){if(busy)return;busy=true;connect.setEnabled(false);message(s);io.execute(()->{try{w.run();runOnUiThread(()->{if(isDestroyed())return;busy=false;connect.setEnabled(true);success.run();});}catch(Exception e){runOnUiThread(()->{if(isDestroyed())return;busy=false;connect.setEnabled(true);message(s+" — "+failure(e));});}});}
 void select(String ip){if(busy)return;try{String t=prefs.getString("token:"+ip,""),f=prefs.getString("cert:"+ip,"");if(t.isEmpty()||f.isEmpty()){pair(ip);return;}FireClient c=new FireClient(ip,t,f);client=c;device.setText(ip);prefs.edit().putString("last",ip).apply();enableControls(true);message("Saved pairing — reconnects on first command");}catch(Exception e){message(failure(e));}}
 void pair(String ip){try{FireClient c=new FireClient(ip,"","");pending=c;job("Requesting pairing PIN…",c::startPair,()->pinDialog(c));}catch(Exception e){message(failure(e));}}
 void pinDialog(FireClient c){EditText input=new EditText(this);input.setInputType(InputType.TYPE_CLASS_NUMBER);input.setHint("4-digit PIN");input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4)});
 AlertDialog d=new AlertDialog.Builder(this).setTitle("Enter the PIN on your TV").setMessage("Pair only with your own TV on trusted Wi-Fi.").setView(input).setNegativeButton("Cancel",(a,b)->{pending=null;message("Pairing cancelled");}).setPositiveButton("Pair",null).create();
 d.setOnShowListener(x->d.getButton(-1).setOnClickListener(v->{String pin=input.getText().toString();if(!pin.matches("[0-9]{4}")){input.setError("Enter four digits");return;}d.dismiss();job("Verifying PIN…",()->c.verify(pin),()->{client=c;pending=null;Set<String> all=new HashSet<>(prefs.getStringSet("ips",Collections.emptySet()));all.add(c.ip);prefs.edit().putStringSet("ips",all).putString("last",c.ip).putString("token:"+c.ip,c.token).putString("cert:"+c.ip,c.fingerprint).apply();device.setText(c.ip);enableControls(true);message("PIN accepted — try the directional buttons");});}));d.show();}
 void devices(){if(busy)return;if(holdTarget!=null){releaseHold();return;}List<String> saved=new ArrayList<>(prefs.getStringSet("ips",Collections.emptySet()));Collections.sort(saved);List<String> opts=new ArrayList<>();opts.add("Discover on Wi-Fi");opts.add("Enter TV IP address");if(pending!=null)opts.add("Retry pairing PIN");if(client!=null)opts.add("Re-pair current TV");int offset=opts.size();for(String ip:saved)opts.add("Saved: "+ip);new AlertDialog.Builder(this).setTitle("Fire TV devices").setItems(opts.toArray(new String[0]),(d,i)->{if(i>=offset){select(saved.get(i-offset));return;}String s=opts.get(i);if(i==0)discover();else if(i==1)manual();else if(s.startsWith("Retry"))pinDialog(pending);else pair(client.ip);}).show();}
 void manual(){EditText input=new EditText(this);input.setSingleLine();input.setInputType(InputType.TYPE_CLASS_PHONE);input.setHint("192.168.1.100");new AlertDialog.Builder(this).setTitle("Fire TV IP address").setMessage("Settings → My Fire TV → About → Network").setView(input).setNegativeButton("Cancel",null).setPositiveButton("Connect",(d,w)->select(input.getText().toString().trim())).show();}
 void discover(){List<String> found=new ArrayList<>();job("Looking for Fire TVs…",()->{WifiManager wifi=(WifiManager)getApplicationContext().getSystemService(WIFI_SERVICE);WifiManager.MulticastLock lock=wifi==null?null:wifi.createMulticastLock("fire-discovery");try{if(lock!=null)lock.acquire();found.addAll(Discovery.scan());}finally{if(lock!=null&&lock.isHeld())lock.release();}},()->{if(found.isEmpty()){message("No TVs discovered — try manual IP");manual();return;}new AlertDialog.Builder(this).setTitle("Select a Fire TV").setItems(found.toArray(new String[0]),(d,i)->select(found.get(i))).setNeutralButton("Manual IP",(d,w)->manual()).setNegativeButton("Cancel",null).show();});}
 interface Command{void send(FireClient c)throws Exception;}
 void command(Command cmd){FireClient c=client;if(c==null||!paired||busy||commandPending||holdStarting||holdReleasing||holdUncertain)return;commandPending=true;io.execute(()->{try{cmd.send(c);runOnUiThread(()->{commandPending=false;if(client==c&&!isDestroyed())message("Connected");});}catch(Exception e){runOnUiThread(()->{commandPending=false;if(client==c&&!isDestroyed())message("Command failed — "+failure(e));});}});}
 void sendDirection(String key){
  final int ms=stepMillis(stepProgress);
  command(c->c.direction(key,ms));
 }
 void repeat(Button b,String key){
  b.setOnTouchListener(new View.OnTouchListener(){
   boolean held;
   final Runnable tick=new Runnable(){public void run(){
    if(!held||!b.isEnabled()||!hasWindowFocus()){held=false;b.setPressed(false);return;}
    if(!busy&&!commandPending)sendDirection(key);
    handler.postDelayed(this,100);
   }};
   public boolean onTouch(View v,MotionEvent e){
    switch(e.getActionMasked()){
     case MotionEvent.ACTION_DOWN:
      if(!b.isEnabled())return false;
      held=true;b.setPressed(true);b.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
      sendDirection(key);handler.postDelayed(tick,Math.max(420,stepMillis(stepProgress)+200));return true;
     case MotionEvent.ACTION_UP:
     case MotionEvent.ACTION_CANCEL:
      held=false;b.setPressed(false);handler.removeCallbacks(tick);return true;
     default:return true;
    }
   }
  });
  b.setOnClickListener(v->sendDirection(key));
 }
 void createTrackpad(){
  padPanel=new LinearLayout(this);padPanel.setOrientation(1);padPanel.setClipChildren(true);
  FrameLayout.LayoutParams panelParams=new FrameLayout.LayoutParams(-1,0,Gravity.BOTTOM);
  panelParams.setMargins(dp(5),0,dp(5),dp(4));movementArea.addView(padPanel,panelParams);
  padSurface=label("↕  ↔\nDrag to move · Tap to select",16);
  padSurface.setGravity(Gravity.CENTER);padSurface.setTextColor(0xffe1e1e1);
  padSurface.setContentDescription("Trackpad: drag to move, tap to select");padSurface.setClickable(true);padSurface.setFocusable(true);
  paintPad(false);padPanel.addView(padSurface,new LinearLayout.LayoutParams(-1,-1));
  padSurface.setOnClickListener(v->padClick());
  padSurface.setOnTouchListener((v,event)->handlePad(event));
  refreshHold();
 }
 void updateMovementLabel(){if(movementLabel!=null)movementLabel.setText(padMode?"Trackpad sensitivity   •   "+padSensitivity+"%":stepText());}
 void syncMovementSlider(){
  settingSlider=true;
  movementSlider.setMax(padMode?35:MAX_STEP_PROGRESS);
  movementSlider.setProgress(padMode?(padSensitivity-25)/5:stepProgress);
  movementSlider.setContentDescription(padMode?"Trackpad sensitivity":"Arrow movement step size");
  settingSlider=false;updateMovementLabel();
 }
 void applyMovementLayout(float f){
  if(movementArea==null||wheel==null||padPanel==null)return;
  openFraction=f;
  int width=movementArea.getWidth();if(width<=0)width=getResources().getDisplayMetrics().widthPixels-dp(24);
  int h=Math.round(padHeight*f);
  FrameLayout.LayoutParams pad=(FrameLayout.LayoutParams)padPanel.getLayoutParams();pad.height=h;padPanel.setLayoutParams(pad);
  padPanel.setVisibility(h>0?View.VISIBLE:View.GONE);
  int remaining=movementHeight-h-dp(12);
  int size=Math.max(dp(100),Math.min(width-dp(20),remaining));
  FrameLayout.LayoutParams wp=(FrameLayout.LayoutParams)wheel.getLayoutParams();wp.width=wp.height=size;wp.topMargin=Math.max(0,(remaining-size)/2+dp(4));wheel.setLayoutParams(wp);
 }
 void refreshHold(){
  if(holdButton==null)return;
  String title=holdReleasing?"Releasing…":holdStarting?"Cancel hold":holdUncertain?"Retry release":holdTarget!=null?"Release":"Hold";
  holdButton.setText(title);
  holdButton.setBackground(buttonSkin(holdTarget!=null,holdTarget!=null));
  if(wheel!=null)wheel.invalidate();
  if(padSurface!=null)padSurface.setText(holdTarget!=null?"↕  ↔\nHold active · Drag to move":"↕  ↔\nDrag to move · Tap to select");
 }
 void startHold(){
  if(!paired||busy||client==null||holdTarget!=null||isDestroyed())return;
  stopPad();padGesture++;
  final FireClient target=client;
  holdTarget=target;holdStarting=true;holdUncertain=false;refreshHold();
  message("Pressing select…");
  io.execute(()->{
   try{
    target.keyAction("select","keyDown");
    runOnUiThread(()->{
     if(holdTarget!=target)return;
     holdStarting=false;refreshHold();
     if(!holdReleasing&&!isDestroyed())message("Select held — move, then tap Release");
    });
   }catch(Exception error){
    runOnUiThread(()->{
     if(holdTarget!=target)return;
     holdStarting=false;holdUncertain=true;
     if(!holdReleasing&&!isDestroyed()){message("Hold failed — "+failure(error));releaseHold();}
    });
   }
  });
 }
 void releaseHold(){
  final FireClient target=holdTarget;
  if(target==null||holdReleasing)return;
  stopPad();padGesture++;holdReleasing=true;refreshHold();
  // Queue behind any in-flight direction or key-down. Never discard key-up merely because a command is busy.
  io.execute(()->{
   Exception error=null;
   for(int attempt=0;attempt<2;attempt++){
    try{target.keyAction("select","keyUp");error=null;break;}
    catch(Exception ex){error=ex;}
   }
   final Exception result=error;
   runOnUiThread(()->{
    if(holdTarget!=target)return;
    holdStarting=false;holdReleasing=false;
    if(result==null){holdTarget=null;holdUncertain=false;if(!isDestroyed())message("Select released");}
    else{holdUncertain=true;if(!isDestroyed())message("Release not confirmed — tap Retry release");}
    refreshHold();
   });
  });
 }
 void paintPad(boolean active){
  if(padSurface==null)return;
  padSurface.setBackground(gradient(active?new int[]{0xff353535,0xff444444}:new int[]{0xff515151,0xff353535},active?0xffff932f:0xff929292,19));
 }
 void setPadMode(boolean on){setPadMode(on,true);}
 void setPadMode(boolean on,boolean animate){
  stopPad();padGesture++;padMode=on;
  modeButton.setText(on?"Trackpad  ▾":"Arrows  ▾");modeButton.setBackground(buttonSkin(false,on));
  prefs.edit().putBoolean("padMode",on).apply();syncMovementSlider();
  if(layoutAnimator!=null)layoutAnimator.cancel();
  if(!animate){applyMovementLayout(on?1f:0f);return;}
  layoutAnimator=ValueAnimator.ofFloat(openFraction,on?1f:0f);
  layoutAnimator.setDuration(260);layoutAnimator.setInterpolator(new DecelerateInterpolator());
  layoutAnimator.addUpdateListener(a->applyMovementLayout((Float)a.getAnimatedValue()));layoutAnimator.start();
 }
 void stopPad(){
  handler.removeCallbacks(padTick);
  padTouch=false;padPointer=-1;padX=padY=0;
  if(padSurface!=null){padSurface.getParent().requestDisallowInterceptTouchEvent(false);paintPad(false);}
 }
 void padClick(){
  if(!padMode||!paired||busy||client==null||holdTarget!=null)return;
  final FireClient expected=client;final int gesture=padGesture;
  final long expires=SystemClock.uptimeMillis()+1000;
  Runnable click=new Runnable(){public void run(){
   if(!padMode||!paired||busy||client!=expected||gesture!=padGesture||!hasWindowFocus()||isDestroyed()||holdTarget!=null)return;
   if(commandPending){if(SystemClock.uptimeMillis()<expires)handler.postDelayed(this,35);return;}
   command(c->c.key("select"));
  }};
  click.run();
 }
 boolean handlePad(MotionEvent event){
  if(!padMode||!paired||busy||!padSurface.isEnabled()){stopPad();return false;}
  switch(event.getActionMasked()){
   case MotionEvent.ACTION_DOWN:
    stopPad();padGesture++;padTouch=true;padMoved=false;padPointer=event.getPointerId(0);
    padDownX=padLastX=event.getX();padDownY=padLastY=event.getY();padStartTime=SystemClock.uptimeMillis();
    padSurface.getParent().requestDisallowInterceptTouchEvent(true);paintPad(true);handler.postDelayed(padTick,35);return true;
   case MotionEvent.ACTION_POINTER_DOWN:
    // Ignore multi-finger gestures until a new single-finger gesture starts.
    stopPad();padGesture++;return true;
   case MotionEvent.ACTION_MOVE:
    if(!padTouch)return true;
    int index=event.findPointerIndex(padPointer);if(index<0){stopPad();return true;}
    float x=event.getX(index),y=event.getY(index);
    if(!padMoved){
     float dx=x-padDownX,dy=y-padDownY;
     if(Math.hypot(dx,dy)<dp(6))return true;
     padMoved=true;
    }
    float density=getResources().getDisplayMetrics().density;
    float gain=padSensitivity/100f;
    padX=clampPad(padX+(x-padLastX)/density*gain);
    padY=clampPad(padY+(y-padLastY)/density*gain);
    padLastX=x;padLastY=y;pumpPad();return true;
   case MotionEvent.ACTION_UP:
    if(!padTouch)return true;
    boolean click=!padMoved&&SystemClock.uptimeMillis()-padStartTime<350
      &&Math.hypot(event.getX()-padDownX,event.getY()-padDownY)<dp(6);
    if(!click&&padMoved)pumpPad();
    stopPad();
    if(click){padSurface.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);padSurface.performClick();}
    return true;
   case MotionEvent.ACTION_CANCEL:stopPad();padGesture++;return true;
   default:return true;
  }
 }
 float clampPad(float value){return Math.max(-90f,Math.min(90f,value));}
 void pumpPad(){
  if(!padTouch||!padMode||!paired||busy||commandPending||client==null||holdStarting||holdReleasing||holdUncertain)return;
  // Coalesce drag deltas into bounded directional pulses, alternating axes when possible.
  boolean horizontal=Math.abs(padX)>=Math.abs(padY);
  float value=horizontal?padX:padY;
  if(Math.abs(value)<3f)return;
  float amount=Math.min(55f,Math.abs(value));
  int ms=Math.max(25,Math.min(165,Math.round(amount*3f)));
  String key=horizontal?(value>0?"dpad_right":"dpad_left"):(value>0?"dpad_down":"dpad_up");
  if(horizontal)padX-=Math.copySign(amount,value);else padY-=Math.copySign(amount,value);
  command(c->c.direction(key,ms));
 }
 @Override protected void onPause(){if(activeKeyboard!=null)activeKeyboard.suspendLive();if(wheel!=null)wheel.clearPress();stopPad();padGesture++;releaseHold();super.onPause();}
 @Override public void onWindowFocusChanged(boolean focused){super.onWindowFocusChanged(focused);if(!focused){if(wheel!=null)wheel.clearPress();stopPad();padGesture++;releaseHold();}}
 void wake(){command(c->{c.activateRemote();c.status();});}
 void confirmPower(){new AlertDialog.Builder(this).setTitle("Toggle TV power?").setMessage("Works only on supported devices or HDMI-CEC setups.").setNegativeButton("Cancel",null).setPositiveButton("Toggle",(d,w)->command(c->c.key("power"))).show();}
 void keyboard(){
  if(!paired||client==null||busy||commandPending||activeKeyboard!=null)return;
  activeKeyboard=new KeyboardPanel(client);activeKeyboard.show();
 }
 void unlockVault(Runnable action,TextView feedback){
  KeyguardManager lock=(KeyguardManager)getSystemService(KEYGUARD_SERVICE);
  if(lock==null||!lock.isDeviceSecure()){feedback.setText("Set a phone PIN, pattern or password before using Saved text.");return;}
  Intent intent=lock.createConfirmDeviceCredentialIntent("Unlock saved text","Confirm your phone screen lock");
  if(intent==null){feedback.setText("Screen-lock authentication unavailable.");return;}
  vaultAfterAuth=action;
  try{startActivityForResult(intent,VAULT_AUTH);}catch(Exception ex){vaultAfterAuth=null;feedback.setText("Could not open phone authentication.");}
 }
 @Override protected void onActivityResult(int request,int result,Intent data){
  super.onActivityResult(request,result,data);
  if(request==VAULT_AUTH){Runnable action=vaultAfterAuth;vaultAfterAuth=null;if(result==RESULT_OK&&action!=null&&!isDestroyed())action.run();}
 }
 final class KeyboardPanel {
  final FireClient target;
  final EditText input;
  final TextView result;
  final Switch live,hide;
  final Button check,legacy,send,backspace,clear,save,load;
  final AlertDialog dialog;
  boolean changing,working,liveReady,closed;
  int generation;
  String confirmed;
  final Runnable pendingSync=()->syncLive();
  KeyboardPanel(FireClient target){
   this.target=target;
   LinearLayout content=new LinearLayout(MainActivity.this);content.setOrientation(1);content.setPadding(dp(16),dp(4),dp(16),dp(10));
   result=label("Open the TV text field. Enable Live to sync edits, or use Send.",13);content.addView(result);
   input=new EditText(MainActivity.this);input.setHint("Type here");
   input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
   input.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_FLAG_NO_EXTRACT_UI);
   input.setMinLines(1);input.setMaxLines(3);input.setSaveEnabled(false);input.setFreezesText(false);
   input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4096)});
   if(Build.VERSION.SDK_INT>=26)input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
   content.addView(input);
   LinearLayout switches=row(content);
   live=new Switch(MainActivity.this);live.setText("Live typing");live.setTextColor(light);switches.addView(live,new LinearLayout.LayoutParams(0,dp(44),1));
   hide=new Switch(MainActivity.this);hide.setText("Hide text");hide.setTextColor(light);switches.addView(hide,new LinearLayout.LayoutParams(0,dp(44),1));
   LinearLayout edit=row(content);backspace=button("Backspace",false);clear=button("Clear",false);edit.addView(backspace,weight(44));edit.addView(clear,weight(44));
   LinearLayout saved=row(content);save=button("Save text",false);load=button("Saved text",false);saved.addView(save,weight(44));saved.addView(load,weight(44));
   LinearLayout actions=row(content);check=button("Check field",false);legacy=button("Legacy",false);send=button("Send",true);
   actions.addView(check,weight(44));actions.addView(legacy,weight(44));actions.addView(send,weight(44));
   ScrollView scroll=new ScrollView(MainActivity.this);scroll.addView(content);
   dialog=new AlertDialog.Builder(MainActivity.this).setTitle("Fire TV keyboard").setView(scroll).setNegativeButton("Close",null).create();
   live.setOnCheckedChangeListener((v,on)->{if(changing)return;if(on)enableLive();else suspendLive();});
   hide.setOnCheckedChangeListener((v,on)->{
    if(on)suspendLive();
    int pos=input.getSelectionEnd();
    input.setTransformationMethod(on?PasswordTransformationMethod.getInstance():null);
    if(pos>=0&&pos<=input.length())input.setSelection(pos);
   });
   input.addTextChangedListener(new TextWatcher(){
    public void beforeTextChanged(CharSequence s,int start,int count,int after){}
    public void onTextChanged(CharSequence s,int start,int before,int count){}
    public void afterTextChanged(Editable e){if(!changing&&liveReady&&live.isChecked())scheduleSync();}
   });
   backspace.setOnClickListener(v->{
    Editable text=input.getText();int a=input.getSelectionStart(),b=input.getSelectionEnd();
    if(a<0||b<0){a=b=text.length();}
    int start=Math.min(a,b),end=Math.max(a,b);
    if(start==end&&start>0)start=Character.offsetByCodePoints(text,start,-1);
    if(start<end)text.delete(start,end);
    if(!liveReady)result.setText("Draft edited. Send to apply, or enable Live typing.");
   });
   clear.setOnClickListener(v->{input.setText("");if(!liveReady)result.setText("Draft cleared. Send attempts to clear the TV field.");});
   check.setOnClickListener(v->manual(0));legacy.setOnClickListener(v->manual(1));send.setOnClickListener(v->manual(2));
   save.setOnClickListener(v->saveText());load.setOnClickListener(v->loadText());
   dialog.setOnDismissListener(d->{closed=true;suspendLive();changing=true;input.setText("");confirmed=null;vaultAfterAuth=null;if(activeKeyboard==this)activeKeyboard=null;});
  }
  void show(){dialog.show();if(dialog.getWindow()!=null){dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);}}
  boolean valid(){return !closed&&dialog.isShowing()&&!isDestroyed()&&paired&&client==target;}
  void suspendLive(){
   generation++;liveReady=false;confirmed=null;handler.removeCallbacks(pendingSync);
   changing=true;live.setChecked(false);changing=false;
  }
  void setText(String text){changing=true;input.setText(text);input.setSelection(input.length());changing=false;}
  void scheduleSync(){handler.removeCallbacks(pendingSync);handler.postDelayed(pendingSync,280);}
  void working(boolean on){
   working=on;busy=on;connect.setEnabled(!on);
   check.setEnabled(!on);legacy.setEnabled(!on);send.setEnabled(!on);save.setEnabled(!on);load.setEnabled(!on);
  }
  void enableLive(){
   if(!valid()||working||busy||hide.isChecked()){suspendLive();result.setText("Live needs an available, non-hidden text field.");return;}
   final String draft=input.getText().toString();final int token=++generation;
   working(true);result.setText("Reading TV field…");
   io.execute(()->{
    FireClient.KeyboardState state=null;String error=null;
    try{state=target.keyboardState();if(!state.readable())throw new java.io.IOException("This TV field cannot be read; use manual Send");}
    catch(Exception ex){error=failure(ex);}
    final FireClient.KeyboardState observed=state;final String problem=error;
    runOnUiThread(()->{
     if(isDestroyed())return;working(false);
     if(!valid()||generation!=token||!live.isChecked())return;
     if(problem!=null){suspendLive();result.setText(problem);return;}
     if(!draft.isEmpty()&&!draft.equals(observed.text)){suspendLive();result.setText("Draft differs from TV. Send it manually, or clear the draft and enable Live again.");return;}
     if(observed.text.length()>4096){suspendLive();result.setText("TV field is too long for live editing.");return;}
     if(!input.getText().toString().equals(draft)){suspendLive();result.setText("Draft changed while connecting. Enable Live again.");return;}
     confirmed=observed.text;setText(confirmed);liveReady=true;result.setText("Live typing ready. Edits, Backspace and Clear sync to the TV.");
    });
   });
  }
  void syncLive(){
   if(!valid()||!liveReady||!live.isChecked())return;
   if(working||busy){scheduleSync();return;}
   final String next=input.getText().toString(),previous=confirmed;final int token=generation;
   if(previous==null||next.equals(previous))return;
   working(true);result.setText("Updating TV…");
   io.execute(()->{
    String error=null;try{target.replaceVerified(previous,next);}catch(Exception ex){error=failure(ex);}
    final String problem=error;
    runOnUiThread(()->{
     if(isDestroyed())return;working(false);
     if(!valid()||generation!=token||!liveReady)return;
     if(problem!=null){suspendLive();result.setText(problem);return;}
     confirmed=next;result.setText("Live — TV text confirmed");
     if(!input.getText().toString().equals(confirmed))scheduleSync();
    });
   });
  }
  void manual(int kind){
   if(!valid()||working||busy||commandPending)return;
   final String draft=input.getText().toString();
   suspendLive();working(true);result.setText(kind==0?"Checking TV keyboard…":"Sending text…");
   io.execute(()->{
    String feedback;
    try{
     if(kind==0){FireClient.KeyboardState state=target.keyboardState();feedback=state.summary()+(state.readable()?" — live editing may be supported.":" — live readback unavailable.");}
     else if(kind==1){target.legacyText(draft);feedback="Legacy request accepted. Check the TV field.";}
     else if(draft.isEmpty()){
      FireClient.KeyboardState state=target.keyboardState();
      if(!state.readable())throw new java.io.IOException("Cannot verify clearing this TV field");
      target.replaceVerified(state.text,"");feedback="TV field confirmed empty.";
     }else feedback=target.checkedText(draft);
    }catch(Exception ex){feedback="Keyboard request failed — "+failure(ex);}
    final String output=feedback;
    runOnUiThread(()->{if(isDestroyed())return;working(false);if(valid())result.setText(output);message(output);});
   });
  }
  void saveText(){
   if(!valid()||working)return;
   final String value=input.getText().toString();
   if(value.isEmpty()){result.setText("Enter text before saving.");return;}
   suspendLive();
   EditText name=new EditText(MainActivity.this);name.setSingleLine(true);name.setHint("e.g. Streaming account email");name.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);name.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
   name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(80)});
   AlertDialog naming=new AlertDialog.Builder(MainActivity.this).setTitle("Save encrypted text").setMessage("Use a label, not your password, as the name. Saved values stay on this phone.").setView(name).setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->{
    String label=name.getText().toString().trim();if(label.isEmpty()){result.setText("A label is required.");return;}
    unlockVault(()->{if(!valid())return;try{new TextVault(MainActivity.this).save(label,value);result.setText("Saved securely on this phone.");}catch(Exception ex){result.setText("Could not save encrypted text. Confirm screen lock and try again.");}},result);
   }).create();naming.show();naming.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
  }
  void loadText(){
   if(!valid()||working)return;
   suspendLive();
   unlockVault(()->{
    if(!valid())return;
    try{
     TextVault vault=new TextVault(MainActivity.this);
     List<String> names=vault.names();
     if(names.isEmpty()){result.setText("No saved text yet.");return;}
     AlertDialog picker=new AlertDialog.Builder(MainActivity.this).setTitle("Saved text").setItems(names.toArray(new String[0]),(d,i)->{
      String name=names.get(i);
      AlertDialog options=new AlertDialog.Builder(MainActivity.this).setTitle(name).setItems(new String[]{"Load into editor","Delete saved entry"},(x,which)->{
       try{
        if(which==0){String value=vault.load(name);if(value==null)throw new java.io.IOException("Missing entry");suspendLive();hide.setChecked(true);setText(value);result.setText("Loaded locally. Focus the intended TV field, then tap Send. Nothing sent yet.");}
        else{
         AlertDialog confirm=new AlertDialog.Builder(MainActivity.this).setTitle("Delete saved text?").setMessage(name).setNegativeButton("Cancel",null).setPositiveButton("Delete",(c,w)->{try{vault.remove(name);result.setText("Saved entry deleted.");}catch(Exception ex){result.setText("Unlock Saved text again to delete.");}}).create();confirm.show();confirm.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }
       }catch(Exception ex){result.setText("Unlock Saved text again to access this entry.");}
      }).create();options.show();options.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
     }).setNegativeButton("Close",null).create();picker.show();picker.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }catch(Exception ex){result.setText("Unable to unlock saved text. Check your screen lock.");}
   },result);
  }
 }
 final class Wheel extends View {
  final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
  final Path segment=new Path();
  final String[] directions={"dpad_up","dpad_right","dpad_down","dpad_left"};
  int pressed=-1,pointer=-1;
  final Runnable pulse=new Runnable(){public void run(){if(pressed<0||pressed>3||!isEnabled()||!hasWindowFocus()){clearPress();return;}if(!busy&&!commandPending)sendDirection(directions[pressed]);handler.postDelayed(this,100);}};
  Wheel(Context context){
   super(context);setLayerType(View.LAYER_TYPE_SOFTWARE,null);setFocusable(true);setClickable(true);
   setContentDescription("Directional wheel. Up, right, down, left and center OK.");
   // Top sector, in normalized 300 x 300 coordinates; rotate for the other directions.
   RectF outer=new RectF(18,18,282,282),inner=new RectF(96,96,204,204);
   segment.arcTo(outer,-132,84,true);segment.arcTo(inner,-48,-84,false);segment.close();
  }
  void color(int c){p.setShader(null);p.setStyle(Paint.Style.FILL);p.setColor(c);p.clearShadowLayer();p.setPathEffect(null);}
  void fillGradient(float y1,float y2,int top,int bottom){color(Color.WHITE);p.setShader(new LinearGradient(0,y1,0,y2,top,bottom,Shader.TileMode.CLAMP));}
  @Override protected void onDraw(Canvas canvas){
   super.onDraw(canvas);
   float size=Math.min(getWidth(),getHeight());if(size<=0)return;
   canvas.save();canvas.translate((getWidth()-size)/2f,(getHeight()-size)/2f);canvas.scale(size/300f,size/300f);
   color(0xff140b05);p.setShadowLayer(8,0,3,0xaa000000);canvas.drawCircle(150,151,142,p);
   fillGradient(8,292,0xff4b4b4b,0xff150a03);canvas.drawCircle(150,150,140,p);
   color(0xff0c0c0c);canvas.drawCircle(150,150,137,p);
   color(0xffbd590e);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.7f);canvas.drawCircle(150,150,140,p);
   for(int i=0;i<4;i++){
    canvas.save();canvas.rotate(i*90f,150,150);
    boolean down=pressed==i;
    color(0xff050505);p.setPathEffect(new CornerPathEffect(8));p.setShadowLayer(4,0,3,0xcc000000);canvas.drawPath(segment,p);
    if(down)canvas.translate(0,2);
    fillGradient(18,110,down?0xff743000:0xff414141,down?0xffa54a07:0xff202020);p.setPathEffect(new CornerPathEffect(8));canvas.drawPath(segment,p);
    color(down?0xffffaa35:0xff5a5a5a);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.4f);p.setPathEffect(new CornerPathEffect(8));canvas.drawPath(segment,p);
    color(down?0xffffc663:0xffff971c);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(6);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
    Path arrow=new Path();arrow.moveTo(136,64);arrow.lineTo(150,50);arrow.lineTo(164,64);canvas.drawPath(arrow,p);
    canvas.restore();
   }
   boolean down=pressed==4||holdTarget!=null;
   color(0xff5d2000);p.setShadowLayer(5,0,3,0xbb000000);canvas.drawCircle(150,152,48,p);
   fillGradient(105,195,down?0xffa83a00:0xffffa224,down?0xffff9320:0xffbb3900);canvas.drawCircle(150,down?152:149,46,p);
   color(down?0xffffcd6c:0xffffa839);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2);canvas.drawCircle(150,down?152:149,45,p);
   color(0xfffff7ee);p.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));p.setTextSize(28);p.setTextAlign(Paint.Align.CENTER);canvas.drawText("OK",150,160,p);
   canvas.restore();
  }
  int hit(float x,float y){
   float size=Math.min(getWidth(),getHeight());if(size<=0)return -1;
   float dx=(x-getWidth()/2f)*300f/size,dy=(y-getHeight()/2f)*300f/size;
   double radius=Math.hypot(dx,dy);if(radius<=52)return 4;if(radius>142||radius<54)return -1;
   double angle=Math.toDegrees(Math.atan2(dx,-dy));return ((int)Math.floor((angle+45+360)/90))%4;
  }
  void clearPress(){handler.removeCallbacks(pulse);pressed=-1;pointer=-1;invalidate();}
  @Override public boolean onTouchEvent(MotionEvent event){
   if(!isEnabled()){clearPress();return false;}
   switch(event.getActionMasked()){
    case MotionEvent.ACTION_DOWN:
     int h=hit(event.getX(),event.getY());if(h<0)return false;
     clearPress();pressed=h;pointer=event.getPointerId(0);getParent().requestDisallowInterceptTouchEvent(true);performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);invalidate();
     if(h<4){sendDirection(directions[h]);handler.postDelayed(pulse,Math.max(420,stepMillis(stepProgress)+200));}
     return true;
    case MotionEvent.ACTION_MOVE:return true;
    case MotionEvent.ACTION_POINTER_DOWN:clearPress();getParent().requestDisallowInterceptTouchEvent(false);return true;
    case MotionEvent.ACTION_UP:
     boolean click=pressed==4&&hit(event.getX(),event.getY())==4;
     clearPress();getParent().requestDisallowInterceptTouchEvent(false);if(click)performClick();return true;
    case MotionEvent.ACTION_CANCEL:clearPress();getParent().requestDisallowInterceptTouchEvent(false);return true;
    default:return true;
   }
  }
  @Override public boolean performClick(){super.performClick();if(holdTarget!=null)releaseHold();else command(c->c.key("select"));return true;}
 }

 @Override protected void onDestroy(){vaultAfterAuth=null;if(activeKeyboard!=null)activeKeyboard.suspendLive();if(layoutAnimator!=null)layoutAnimator.cancel();if(wheel!=null)wheel.clearPress();stopPad();padGesture++;releaseHold();handler.removeCallbacksAndMessages(null);io.shutdown();super.onDestroy();}
}
