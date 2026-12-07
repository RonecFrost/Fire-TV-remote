package dev.ron.locremote;
import android.app.*;
import android.os.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.drawable.*;
import android.net.wifi.WifiManager;
import android.view.*;
import android.widget.*;
import android.text.InputType;
import java.util.*;
import java.util.concurrent.*;
public class MainActivity extends Activity {
 final Handler handler=new Handler(Looper.getMainLooper());
 final ExecutorService io=Executors.newSingleThreadExecutor();
 final int bg=0xff15181e,panel=0xff303640,accent=0xff365c85,light=0xfff1f4f7;
 SharedPreferences prefs;TextView status,device;LinearLayout controls;Button connect;FireClient client,pending;
 boolean busy,paired,commandPending;
 LinearLayout arrowsPanel,padPanel;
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
 @Override public void onCreate(Bundle saved){super.onCreate(saved);prefs=getSharedPreferences("devices",MODE_PRIVATE);getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(bg);
 ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(16),dp(14),dp(16),dp(16));root.setBackgroundColor(bg);scroll.addView(root);setContentView(scroll);
 TextView title=label("Local Fire Remote v0.6",26);root.addView(title);device=label("No device selected",16);root.addView(device);status=label("Choose your Fire TV",13);root.addView(status);
 LinearLayout devices=row(root);connect=button("Devices",true);devices.addView(connect,weight(54));connect.setOnClickListener(v->devices());
 controls=new LinearLayout(this);controls.setOrientation(1);root.addView(controls);
 LinearLayout wakeRow=row(controls);add(wakeRow,"Wake",false,()->wake());add(wakeRow,"Power",false,()->confirmPower());
 LinearLayout modeRow=row(controls);
 modeButton=button("Switch to trackpad",true);modeRow.addView(modeButton,weight(48));
 holdButton=button("Hold",false);modeRow.addView(holdButton,weight(48));
 holdButton.setOnClickListener(v->{v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);if(holdTarget==null)startHold();else releaseHold();});
 TextView holdHint=label("Hold to grab a scrollbar. Move, then tap Release.",12);controls.addView(holdHint);
 arrowsPanel=new LinearLayout(this);arrowsPanel.setOrientation(1);controls.addView(arrowsPanel);
 int oldMode=Math.max(0,Math.min(3,prefs.getInt("stepMode",1)));
 int[] migrated={0,11,49,131};
 stepProgress=Math.max(0,Math.min(MAX_STEP_PROGRESS,prefs.getInt("stepProgress",migrated[oldMode])));
 TextView stepLabel=label(stepText(),14);arrowsPanel.addView(stepLabel);
 SeekBar steps=new SeekBar(this);
 steps.setMax(MAX_STEP_PROGRESS);steps.setProgress(stepProgress);
 steps.setContentDescription("Directional movement step size");
 steps.setProgressTintList(ColorStateList.valueOf(0xff80b6ed));
 steps.setThumbTintList(ColorStateList.valueOf(0xff80b6ed));
 arrowsPanel.addView(steps,new LinearLayout.LayoutParams(-1,dp(48)));
 LinearLayout stepEnds=row(arrowsPanel);
 TextView precision=label("Precision",12),distance=label("Long distance",12);
 distance.setGravity(Gravity.RIGHT);
 stepEnds.addView(precision,new LinearLayout.LayoutParams(0,-2,1));
 stepEnds.addView(distance,new LinearLayout.LayoutParams(0,-2,1));
 steps.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
  public void onProgressChanged(SeekBar bar,int progress,boolean fromUser){stepProgress=progress;stepLabel.setText(stepText());if(fromUser)prefs.edit().putInt("stepProgress",progress).apply();}
  public void onStartTrackingTouch(SeekBar bar){bar.getParent().requestDisallowInterceptTouchEvent(true);}
  public void onStopTrackingTouch(SeekBar bar){bar.getParent().requestDisallowInterceptTouchEvent(false);prefs.edit().putInt("stepProgress",stepProgress).apply();}
 });
 String[][] keys={{"","▲",""},{"◀","OK","▶"},{"","▼",""}};
 String[][] actions={{"","dpad_up",""},{"dpad_left","select","dpad_right"},{"","dpad_down",""}};
 for(int i=0;i<3;i++){LinearLayout r=row(arrowsPanel);for(int j=0;j<3;j++){String a=actions[i][j];if(a.isEmpty())r.addView(new View(this),weight(74));else{Button b=button(keys[i][j],a.equals("select"));b.setTextSize(26);b.setContentDescription(a);r.addView(b,weight(74));if(a.equals("select"))b.setOnClickListener(v->{if(holdTarget==null)command(c->c.key(a));else releaseHold();});else repeat(b,a);}}}
 createTrackpad();
 modeButton.setOnClickListener(v->setPadMode(!padMode));
 setPadMode(prefs.getBoolean("padMode",false));
 LinearLayout nav=row(controls);add(nav,"Back",false,()->command(c->c.key("back")));add(nav,"Home",true,()->command(c->c.key("home")));add(nav,"Menu",false,()->command(c->c.key("menu")));
 LinearLayout media=row(controls);add(media,"Rewind",false,()->command(c->c.scan("backward")));add(media,"Play / Pause",false,()->command(FireClient::play));add(media,"Forward",false,()->command(c->c.scan("forward")));
 LinearLayout extra=row(controls);add(extra,"Keyboard",false,()->keyboard());add(extra,"Apps",false,()->apps());
 TextView hint=label("Local Wi-Fi only · No account or ads",12);hint.setGravity(Gravity.CENTER);root.addView(hint);
 String last=prefs.getString("last","");enableControls(false);if(!last.isEmpty())select(last);
 }
 TextView label(String s,int size){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(light);return t;}
 Button button(String s,boolean primary){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextSize(15);b.setTextColor(light);b.setPadding(dp(4),0,dp(4),0);GradientDrawable d=new GradientDrawable();d.setColor(primary?accent:panel);d.setCornerRadius(dp(16));b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x44ffffff),d,null));b.setMinHeight(0);b.setMinimumHeight(0);return b;}
 LinearLayout row(LinearLayout p){LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER_VERTICAL);p.addView(r,new LinearLayout.LayoutParams(-1,-2));return r;}
 LinearLayout.LayoutParams weight(int h){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(h),1);p.setMargins(dp(4),dp(4),dp(4),dp(4));return p;}
 void add(LinearLayout r,String s,boolean p,Runnable task){Button b=button(s,p);r.addView(b,weight(58));b.setOnClickListener(v->{v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);if(holdTarget!=null){releaseHold();return;}task.run();});}
 void enableControls(boolean on){paired=on;controls.setAlpha(on?1f:.55f);enable(controls,on);}
 void enable(View v,boolean on){v.setEnabled(on);if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)enable(g.getChildAt(i),on);}}
 void message(String s){status.setText(s);}
 String failure(Exception e){if(e instanceof FireClient.HttpError){int c=((FireClient.HttpError)e).code;if(c==401||c==403)return "Pairing rejected — re-pair in Devices";}if(e instanceof java.net.SocketTimeoutException||e instanceof java.net.ConnectException)return "TV unreachable — check Wi-Fi";return e.getMessage()==null?e.getClass().getSimpleName():e.getMessage();}
 interface Work{void run()throws Exception;}
 void job(String s,Work w,Runnable success){if(busy)return;busy=true;connect.setEnabled(false);message(s);io.execute(()->{try{w.run();runOnUiThread(()->{if(isDestroyed())return;busy=false;connect.setEnabled(true);success.run();});}catch(Exception e){runOnUiThread(()->{if(isDestroyed())return;busy=false;connect.setEnabled(true);message(s+" — "+failure(e));});}});}
 void select(String ip){if(busy)return;try{String t=prefs.getString("token:"+ip,""),f=prefs.getString("cert:"+ip,"");if(t.isEmpty()||f.isEmpty()){pair(ip);return;}FireClient c=new FireClient(ip,t,f);client=c;device.setText(ip);prefs.edit().putString("last",ip).apply();enableControls(true);message("Saved pairing — ready to control");}catch(Exception e){message(failure(e));}}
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
  padPanel=new LinearLayout(this);padPanel.setOrientation(1);controls.addView(padPanel);
  padSensitivity=Math.max(25,Math.min(200,prefs.getInt("padSensitivity",75)));
  TextView sensitivity=label("Trackpad sensitivity: "+padSensitivity+"%",14);padPanel.addView(sensitivity);
  SeekBar slider=new SeekBar(this);slider.setMax(35);slider.setProgress((padSensitivity-25)/5);
  slider.setProgressTintList(ColorStateList.valueOf(0xff80b6ed));slider.setThumbTintList(ColorStateList.valueOf(0xff80b6ed));
  slider.setContentDescription("Trackpad sensitivity");
  padPanel.addView(slider,new LinearLayout.LayoutParams(-1,dp(44)));
  slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onProgressChanged(SeekBar bar,int progress,boolean fromUser){padSensitivity=25+progress*5;sensitivity.setText("Trackpad sensitivity: "+padSensitivity+"%");if(fromUser)prefs.edit().putInt("padSensitivity",padSensitivity).apply();}
   public void onStartTrackingTouch(SeekBar bar){bar.getParent().requestDisallowInterceptTouchEvent(true);}
   public void onStopTrackingTouch(SeekBar bar){bar.getParent().requestDisallowInterceptTouchEvent(false);}
  });
  padSurface=label("TRACKPAD\n\nDrag to move\nTap to select",18);
  padSurface.setGravity(Gravity.CENTER);padSurface.setContentDescription("Trackpad: drag to move, tap to select");padSurface.setClickable(true);padSurface.setFocusable(true);
  paintPad(false);
  LinearLayout.LayoutParams surfaceParams=new LinearLayout.LayoutParams(-1,dp(230));surfaceParams.setMargins(dp(4),dp(4),dp(4),dp(4));padPanel.addView(padSurface,surfaceParams);
  padSurface.setOnClickListener(v->padClick());
  padSurface.setOnTouchListener((v,event)->handlePad(event));
  LinearLayout clicks=row(padPanel);add(clicks,"Click / OK",true,()->{if(holdTarget!=null)releaseHold();else padClick();});
  refreshHold();
 }
 void refreshHold(){
  if(holdButton==null)return;
  String title=holdReleasing?"Releasing…":holdStarting?"Cancel hold":holdUncertain?"Retry release":holdTarget!=null?"Release":"Hold";
  holdButton.setText(title);
  GradientDrawable d=new GradientDrawable();
  d.setColor(holdTarget!=null?0xff98621f:panel);d.setCornerRadius(dp(16));
  holdButton.setBackground(new RippleDrawable(ColorStateList.valueOf(0x44ffffff),d,null));
  if(padSurface!=null)padSurface.setText(holdTarget!=null?"TRACKPAD\n\nHold active — drag to move\nTap Release when finished":"TRACKPAD\n\nDrag to move\nTap to select");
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
  GradientDrawable d=new GradientDrawable();d.setColor(active?0xff263b50:0xff222831);d.setStroke(dp(1),active?0xff80b6ed:0xff465365);d.setCornerRadius(dp(18));padSurface.setBackground(d);
 }
 void setPadMode(boolean on){
  stopPad();padGesture++;padMode=on;
  arrowsPanel.setVisibility(on?View.GONE:View.VISIBLE);
  padPanel.setVisibility(on?View.VISIBLE:View.GONE);
  modeButton.setText(on?"Switch to arrows":"Switch to trackpad");
  prefs.edit().putBoolean("padMode",on).apply();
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
 @Override protected void onPause(){stopPad();padGesture++;releaseHold();super.onPause();}
 @Override public void onWindowFocusChanged(boolean focused){super.onWindowFocusChanged(focused);if(!focused){stopPad();padGesture++;releaseHold();}}
 void wake(){command(c->{c.wake();Thread.sleep(500);c.status();});}
 void confirmPower(){new AlertDialog.Builder(this).setTitle("Toggle TV power?").setMessage("Works only on supported devices or HDMI-CEC setups.").setNegativeButton("Cancel",null).setPositiveButton("Toggle",(d,w)->command(c->c.key("power"))).show();}
 void keyboard(){EditText input=new EditText(this);input.setHint("Type here");new AlertDialog.Builder(this).setTitle("Send text to Fire TV").setMessage("Open a text field on your TV first.").setView(input).setNegativeButton("Cancel",null).setPositiveButton("Send",(d,w)->command(c->c.text(input.getText().toString()))).show();}
 void apps(){String[] names={"Netflix","YouTube","Prime Video","Disney+"};String[] packages={"com.netflix.ninja","com.amazon.firetv.youtube","com.amazon.cloud9","com.disney.disneyplus"};new AlertDialog.Builder(this).setTitle("Launch installed app").setItems(names,(d,i)->command(c->c.launch(packages[i]))).show();}
 @Override protected void onDestroy(){stopPad();padGesture++;releaseHold();handler.removeCallbacksAndMessages(null);io.shutdown();super.onDestroy();}
}
