package kr.k7m.scenekit;

import android.app.*;
import android.content.*;
import android.graphics.Insets;
import android.net.Uri;
import android.os.*;
import android.util.Base64;
import android.view.*;
import android.webkit.*;
import android.widget.FrameLayout;
import java.io.*;
import java.util.ArrayList;

public final class Editor extends Activity {
    private static final String URL="https://scenekit.invalid/index.html";
    private static final int OPEN=10, SAVE=11;
    private WebView web;
    private ValueCallback<Uri[]> callback;
    private final Documents documents=new Documents();
    private boolean choosing;

    @SuppressWarnings("deprecation")
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        FrameLayout root=new FrameLayout(this);
        root.setBackgroundColor(0xff153e36);
        if(Build.VERSION.SDK_INT>=30) {
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((v,w)->{
                Insets bars=w.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                v.setPadding(bars.left,bars.top,bars.right,bars.bottom);
                return WindowInsets.CONSUMED;
            });
        }
        web=new WebView(this);
        root.addView(web,new FrameLayout.LayoutParams(-1,-1));
        setContentView(root);
        WebSettings settings=web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView w,WebResourceRequest r) {
                if (URL.equals(r.getUrl().toString()) && r.isForMainFrame()) {
                    try { return new WebResourceResponse("text/html","UTF-8",getAssets().open("index.html")); }
                    catch(IOException e) { return new WebResourceResponse("text/plain","UTF-8",null); }
                }
                if ("https".equals(r.getUrl().getScheme()) || "http".equals(r.getUrl().getScheme()))
                    return new WebResourceResponse("text/plain","UTF-8",null);
                return null;
            }
            @Override public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r) {
                if (r.hasGesture() && "https://dash.cloudflare.com/".equals(r.getUrl().toString())) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW,r.getUrl())); } catch(ActivityNotFoundException ignored) {}
                }
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient(){
            @Override public boolean onShowFileChooser(WebView w,ValueCallback<Uri[]> cb,FileChooserParams spec) {
                if(callback!=null)callback.onReceiveValue(null);
                callback=cb;
                boolean images=false;
                for (String type:spec.getAcceptTypes()) if(type!=null&&type.contains("image/"))images=true;
                Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType(images?"image/*":"*/*");
                intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,spec.getMode()==FileChooserParams.MODE_OPEN_MULTIPLE);
                try {startActivityForResult(intent,OPEN);}
                catch(ActivityNotFoundException e){callback=null;cb.onReceiveValue(null);}
                return true;
            }
        });
        web.addJavascriptInterface(documents,"SceneNative");
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::askExit);
        }
        web.loadUrl(URL);
    }
    private void ready(boolean ok){
        choosing=false;
        if(web!=null)web.evaluateJavascript("window.sceneSaveReady("+ok+")",null);
    }
    private void allow(ArrayList<Uri> list,Uri uri){
        if(uri!=null&&"content".equals(uri.getScheme())&&!list.contains(uri))list.add(uri);
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        boolean ok=result==RESULT_OK&&data!=null;
        if(request==OPEN&&callback!=null){
            ArrayList<Uri> files=new ArrayList<>();
            if(ok){
                allow(files,data.getData());
                ClipData clips=data.getClipData();
                if(clips!=null)for(int i=0;i<clips.getItemCount();i++)allow(files,clips.getItemAt(i).getUri());
            }
            ValueCallback<Uri[]> cb=callback;callback=null;
            cb.onReceiveValue(files.isEmpty()?null:files.toArray(new Uri[0]));
        }else if(request==SAVE){
            Uri dest=ok?data.getData():null;
            ready(dest!=null&&"content".equals(dest.getScheme())&&documents.open(dest));
        }
    }

    // Only a destination selected by the Android system picker is writable.
    public final class Documents {
        private OutputStream out;
        private synchronized boolean open(Uri uri){
            finish();
            try {
                OutputStream stream=getContentResolver().openOutputStream(uri,"wt");
                if(stream!=null)out=new BufferedOutputStream(stream);
            }catch(Exception ignored){}
            return out!=null;
        }
        @JavascriptInterface public void choose(String name) {
            runOnUiThread(()->{
                if(choosing||name==null||!name.matches("[a-zA-Z0-9._-]{1,100}\\.(zip|sk5)")){ready(false);return;}
                choosing=true;
                Intent save=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE);
                save.setType(name.endsWith(".zip")?"application/zip":"application/octet-stream");
                save.putExtra(Intent.EXTRA_TITLE,name);
                try {startActivityForResult(save,SAVE);}catch(ActivityNotFoundException e){ready(false);}
            });
        }
        @JavascriptInterface public synchronized boolean write(String bytes) {
            try{
                if(out==null||bytes.length()>262144)return false;
                out.write(Base64.decode(bytes,Base64.NO_WRAP));return true;
            }catch(Exception e){return false;}
        }
        @JavascriptInterface public synchronized boolean finish(){
            try{if(out==null)return false;out.close();return true;}
            catch(IOException e){return false;}finally{out=null;}
        }
        @JavascriptInterface public void copy(String text){
            runOnUiThread(()->getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("SceneKit",text)));
        }
    }
    @Override public void onBackPressed(){askExit();}
    private void askExit(){
        if(web==null)return;
        web.evaluateJavascript("(function(){const d=document.querySelector('dialog[open]');if(d){d.close();return false;}return !busy&&!saving;})()",response->{
            if("true".equals(response))new AlertDialog.Builder(Editor.this).setTitle("SceneKit 종료")
                .setMessage("저장하지 않은 작업은 사라집니다. 앱을 종료할까요?")
                .setPositiveButton("종료",(d,i)->finish()).setNegativeButton("계속 편집",null).show();
        });
    }
    @Override protected void onDestroy(){
        documents.finish();
        if(web!=null){web.removeJavascriptInterface("SceneNative");web.destroy();web=null;}
        super.onDestroy();
    }
}
