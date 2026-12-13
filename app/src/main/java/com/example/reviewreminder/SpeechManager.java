package com.example.reviewreminder;

import android.content.Context;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.widget.Toast;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** One generation-aware speech path for system TTS, MiMo presets and cloned voices. */
final class SpeechManager {
    /** Optional lifecycle callback used by preview UIs to drive loading/disabled button states. */
    interface Listener {
        void onState(String label);
        void onDone();
        /** @param fellBack true when MiMo failed and system TTS fallback has already started. */
        void onError(String message,boolean fellBack);
    }

    private static final ExecutorService WORKER=Executors.newCachedThreadPool();
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    private static final long CACHE_LIMIT=64*1024*1024;
    private static final long PREVIEW_SAFETY_MS=20000L;
    private final Context app;
    private TextToSpeech tts;private MediaPlayer player;private Future<?> pending;
    private boolean ttsReady,ttsStarting,active=true;private int generation;private String pendingText,currentText,pendingSystemVoice="",speakProvider=VoiceStore.SYSTEM;private int pendingGeneration,pendingRate=2,speakRate=2;
    private Listener activeListener;
    private int listenerTicket;
    private Runnable safetyTimeout;

    SpeechManager(Context context){app=context.getApplicationContext();}

    void speak(String text,String context){speak(text,context,null,null,-1,null);}

    /**
     * Review playback uses the saved voice. A preview may pass a provider, voice id and rate index
     * that have not been saved yet; null / -1 keep the saved selection.
     */
    void speak(String text,String context,String providerOverride,String voiceOverride,int rateOverride){
        speak(text,context,providerOverride,voiceOverride,rateOverride,null);
    }

    void speak(String text,String context,String providerOverride,String voiceOverride,int rateOverride,Listener listener){
        final String value=text==null?"":text.trim();
        if(value.isEmpty()||!active){if(listener!=null)listener.onError("试听文本不能为空",false);return;}
        stopCurrent();final int ticket=++generation;currentText=value;
        activeListener=listener;
        listenerTicket=ticket;
        scheduleSafetyTimeout(ticket);
        final String provider=providerOverride!=null?providerOverride:VoiceStore.provider(app);
        final String voiceId=providerOverride!=null?(voiceOverride==null?"":voiceOverride):VoiceStore.voiceId(app);
        final int rateIndex=rateOverride>=0?SpeechSettings.rateIndex(rateOverride):Store.prefs(app).getInt("speechRate",2);
        speakProvider=provider;speakRate=rateIndex;
        JSONObject profile=VoiceStore.MIMO.equals(provider)?VoiceStore.profile(app,voiceId):null;
        if(VoiceStore.MIMO.equals(provider)){
            File cached=cacheFile(app,provider,voiceId,profile,value,context,rateIndex);
            if(cached.isFile()){notifyState(ticket,"朗读中…");playFile(cached,ticket);return;}
            if(VoiceStore.speechKey(app).isEmpty()){
                notifyError(ticket,"未配置 MiMo 语音 Key，已回退到系统英文声音",true);
                systemSpeak(value,ticket,provider,rateIndex);
                return;
            }
            if(listener!=null)notifyState(ticket,"合成中…");
            else toast("正在生成语音…");
            pending=WORKER.submit(()->{
                try{byte[] audio=MimoSpeechClient.synthesize(app,value,voiceId,profile,SpeechSettings.rate(rateIndex));writeCache(cached,audio);MAIN.post(()->{if(valid(ticket)){notifyState(ticket,"朗读中…");playFile(cached,ticket);}});}
                catch(Exception e){MAIN.post(()->{if(valid(ticket)){notifyError(ticket,(e.getMessage()==null?"语音生成失败":e.getMessage())+"，已回退到系统英文声音",true);systemSpeak(value,ticket,provider,rateIndex);}});}
            });
        }else{
            notifyState(ticket,"朗读中…");
            systemSpeak(value,ticket,provider,rateIndex);
        }
    }

    private void systemSpeak(String text,int ticket,String provider,int rateIndex){
        if(!valid(ticket))return;
        String systemVoice=VoiceStore.SYSTEM.equals(provider)?Store.prefs(app).getString("speechVoice",""):"";
        if(ttsReady&&tts!=null){
            if(SpeechSettings.configure(tts,systemVoice,rateIndex)){
                notifyState(ticket,"朗读中…");
                int res=tts.speak(text,TextToSpeech.QUEUE_FLUSH,null,"learning-"+ticket);
                if(res!=TextToSpeech.SUCCESS)notifyError(ticket,"设备的英文朗读不可用",false);
            }else notifyError(ticket,"设备的英文朗读不可用",false);
            return;
        }
        pendingText=text;pendingGeneration=ticket;pendingRate=rateIndex;pendingSystemVoice=systemVoice;
        if(tts==null){
            ttsStarting=true;
            notifyState(ticket,"准备语音…");
            tts=new TextToSpeech(app,status->MAIN.post(()->{
                ttsStarting=false;
                if(!active||tts==null)return;
                attachProgressListener(tts);
                ttsReady=status==TextToSpeech.SUCCESS&&SpeechSettings.configure(tts,pendingSystemVoice,pendingRate);
                if(ttsReady&&pendingGeneration==generation&&pendingText!=null){
                    String value=pendingText;pendingText=null;
                    notifyState(generation,"朗读中…");
                    int res=tts.speak(value,TextToSpeech.QUEUE_FLUSH,null,"learning-"+generation);
                    if(res!=TextToSpeech.SUCCESS)notifyError(generation,"设备的英文朗读不可用",false);
                }else if(!ttsReady&&pendingGeneration==generation)notifyError(generation,"设备的英文朗读不可用",false);
            }));
        }else if(!ttsStarting)notifyError(ticket,"英文朗读尚未就绪或当前设备不可用",false);
    }

    private void attachProgressListener(TextToSpeech engine){
        engine.setOnUtteranceProgressListener(new UtteranceProgressListener(){
            @Override public void onStart(String utteranceId){}
            @Override public void onDone(String utteranceId){
                int t=parseTicket(utteranceId);
                MAIN.post(()->{if(valid(t))notifyDone(t);});
            }
            @Override public void onError(String utteranceId){
                int t=parseTicket(utteranceId);
                MAIN.post(()->{if(valid(t))notifyError(t,"设备语音朗读失败",false);});
            }
            @Override public void onError(String utteranceId,int errorCode){
                int t=parseTicket(utteranceId);
                MAIN.post(()->{if(valid(t))notifyError(t,"设备语音朗读失败",false);});
            }
        });
    }

    private static int parseTicket(String utteranceId){
        if(utteranceId==null||!utteranceId.startsWith("learning-"))return -1;
        try{return Integer.parseInt(utteranceId.substring("learning-".length()));}
        catch(Exception e){return -1;}
    }

    private void playFile(File file,int ticket){
        if(!valid(ticket))return;releasePlayer();player=new MediaPlayer();
        try{
            player.setDataSource(file.getAbsolutePath());
            player.setOnPreparedListener(mp->{if(valid(ticket)&&player==mp){notifyState(ticket,"朗读中…");mp.start();}});
            player.setOnCompletionListener(mp->{if(player==mp){releasePlayer();notifyDone(ticket);}});
            player.setOnErrorListener((mp,what,extra)->{if(player==mp){releasePlayer();file.delete();if(valid(ticket)){notifyError(ticket,"音频缓存无法播放，已回退到系统声音",true);systemSpeak(currentText,ticket,speakProvider,speakRate);}}return true;});
            player.prepareAsync();
        }catch(Exception e){releasePlayer();file.delete();if(valid(ticket)){notifyError(ticket,"音频缓存无法播放，已回退到系统声音",true);systemSpeak(currentText,ticket,speakProvider,speakRate);}}
    }

    /** Bounds preview button busy state even if an OEM TTS engine never dispatches onDone(). */
    private void scheduleSafetyTimeout(int ticket){
        cancelSafetyTimeout();
        if(activeListener==null)return;
        Runnable task=()->{if(valid(ticket))notifyDone(ticket);};
        safetyTimeout=task;
        MAIN.postDelayed(task,PREVIEW_SAFETY_MS);
    }
    private void cancelSafetyTimeout(){if(safetyTimeout!=null){MAIN.removeCallbacks(safetyTimeout);safetyTimeout=null;}}
    private void notifyState(int ticket,String label){
        if(activeListener!=null&&listenerTicket==ticket)activeListener.onState(label);
    }
    private void notifyDone(int ticket){
        if(listenerTicket!=ticket)return;
        cancelSafetyTimeout();
        Listener l=activeListener;activeListener=null;
        if(l!=null)l.onDone();
    }
    private void notifyError(int ticket,String message,boolean fellBack){
        if(activeListener!=null&&listenerTicket==ticket){
            Listener l=activeListener;
            if(!fellBack){cancelSafetyTimeout();activeListener=null;}
            l.onError(message,fellBack);
        }else{
            toast(message);
        }
    }

    void stop(){if(!active)return;generation++;stopCurrent();}
    private void stopCurrent(){cancelSafetyTimeout();activeListener=null;pendingText=null;if(pending!=null){pending.cancel(true);pending=null;}releasePlayer();if(tts!=null)tts.stop();}
    void shutdown(){active=false;generation++;stopCurrent();if(tts!=null){tts.shutdown();tts=null;}ttsReady=false;}
    private boolean valid(int ticket){return active&&ticket==generation;}
    private void releasePlayer(){if(player!=null){try{player.stop();}catch(Exception ignored){}player.release();player=null;}}
    private void toast(String text){MAIN.post(()->Toast.makeText(app,text,Toast.LENGTH_LONG).show());}

    static long clearCache(Context c){long freed=0;File[] files=cacheDir(c).listFiles();if(files!=null)for(File file:files)if(file.isFile()){freed+=file.length();file.delete();}return freed;}
    static long cacheSize(Context c){long size=0;File[] files=cacheDir(c).listFiles();if(files!=null)for(File file:files)if(file.isFile())size+=file.length();return size;}
    private static File cacheDir(Context c){File dir=new File(c.getCacheDir(),"speech");if(!dir.exists())dir.mkdirs();return dir;}
    private static File cacheFile(Context c,String provider,String voiceId,JSONObject profile,String text,String context,int rateIndex){
        String version=profile==null?"":profile.optString("version");String model=profile==null?VoiceStore.model(c):"mimo-v2.5-tts-voiceclone";String key=provider+"|"+model+"|"+voiceId+"|"+version+"|"+text+"|en-US|"+SpeechSettings.rate(rateIndex)+"|"+context;
        return new File(cacheDir(c),sha256(key)+".wav");
    }
    private static void writeCache(File target,byte[] audio)throws Exception{File tmp=new File(target.getParentFile(),target.getName()+".tmp");try(FileOutputStream out=new FileOutputStream(tmp)){out.write(audio);out.getFD().sync();}if(!tmp.renameTo(target)){tmp.delete();throw new IllegalStateException("语音缓存写入失败");}trimCache(target.getParentFile());}
    private static void trimCache(File dir){File[] files=dir.listFiles();if(files==null)return;Arrays.sort(files,(a,b)->Long.compare(a.lastModified(),b.lastModified()));long total=0;for(File file:files)total+=file.length();for(File file:files){if(total<=CACHE_LIMIT)break;if(file.isFile()){long size=file.length();if(file.delete())total-=size;}}}
    private static String sha256(String value){try{MessageDigest digest=MessageDigest.getInstance("SHA-256");byte[] bytes=digest.digest(value.getBytes("UTF-8"));StringBuilder out=new StringBuilder();for(byte b:bytes)out.append(String.format(Locale.US,"%02x",b));return out.toString();}catch(Exception e){return Integer.toHexString(value.hashCode());}}
}
