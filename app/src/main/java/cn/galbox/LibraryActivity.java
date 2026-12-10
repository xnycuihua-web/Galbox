package cn.galbox;

import android.app.*;
import android.os.Bundle;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.*;

public class LibraryActivity extends Activity {
    private static final int INK=0xff392f40, MUTED=0xff766778, ROSE=0xff984968, PAPER=0xfffaf5f7, WHITE=-1;
    private LinearLayout page;
    private JSONArray games;
    private boolean detail, scanning;

    public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(PAPER);
        getWindow().setNavigationBarColor(PAPER);
        getWindow().getDecorView().setSystemUiVisibility(8192 | 16);
        try { games=new JSONArray(getPreferences(0).getString("games","[]")); }
        catch(JSONException e){ games=new JSONArray(); }
        home();
    }
    private int dp(int n){ return Math.round(getResources().getDisplayMetrics().density*n); }
    private LinearLayout column(){ LinearLayout v=new LinearLayout(this); v.setOrientation(1); return v; }
    private void pad(View v,int n){ int p=dp(n); v.setPadding(p,p,p,p); }
    private void surface(View v,int color,int radius){
        GradientDrawable bg=new GradientDrawable(); bg.setColor(color); bg.setCornerRadius(dp(radius)); v.setBackground(bg);
    }
    private void begin(boolean inner){
        detail=inner;
        ScrollView sc=new ScrollView(this); sc.setBackgroundColor(PAPER);
        page=column(); pad(page,20); sc.addView(page); setContentView(sc);
    }
    private TextView label(LinearLayout parent,String value,int size,int color,boolean bold){
        TextView t=new TextView(this); t.setText(value); t.setTextColor(color); t.setTextSize(size);
        if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        parent.addView(t); return t;
    }
    private void gap(int size){ page.addView(new Space(this),1,dp(size)); }
    private void action(LinearLayout parent,String title,Runnable task,boolean primary){
        Button b=new Button(this); b.setText(title); b.setAllCaps(false); b.setTextColor(primary?WHITE:ROSE);
        surface(b,primary?ROSE:0xfff1e3e9,14); b.setOnClickListener(v->task.run()); parent.addView(b);
    }
    private void home(){
        begin(false);
        label(page,"GalBox   /   游戏匣",17,ROSE,true); gap(18);
        LinearLayout hero=new LinearLayout(this); surface(hero,WHITE,22); pad(hero,14);
        hero.setGravity(Gravity.CENTER_VERTICAL); page.addView(hero);
        LinearLayout greeting=column(); hero.addView(greeting,new LinearLayout.LayoutParams(0,-2,1));
        label(greeting,"星乃的游戏室",24,INK,true);
        label(greeting,"把喜欢的故事收进匣中。",14,MUTED,false);
        ImageView art=new ImageView(this); art.setImageResource(R.drawable.hoshino); art.setContentDescription("星乃正面立绘");
        art.setScaleType(ImageView.ScaleType.FIT_CENTER); hero.addView(art,dp(105),dp(145));
        gap(18); action(page,scanning?"正在识别游戏…":"＋  导入游戏目录",()->pick(),true);
        gap(24); label(page,"我的游戏库  ·  "+games.length(),21,INK,true); gap(12);
        if(games.length()==0){
            LinearLayout empty=column(); pad(empty,20); surface(empty,WHITE,18); page.addView(empty);
            label(empty,"匣子里还没有游戏",17,INK,true);
            label(empty,"点上方导入，选择一部已解压游戏的文件夹。下次打开就能在这里找到它。",15,MUTED,false);
        }
        for(int i=0;i<games.length();i++){
            JSONObject game=games.optJSONObject(i); if(game==null)continue;
            LinearLayout card=column(); pad(card,18); surface(card,WHITE,18); page.addView(card);
            label(card,game.optString("engine")+"   /   本地作品",13,ROSE,true);
            label(card,game.optString("title"),22,INK,true);
            if (!game.optString("entry").isEmpty()) action(card,"▶  开始游戏",()->launch(game),true);
            card.setOnClickListener(v->show(game)); gap(10);
        }
    }
    private void pick(){
        if(scanning)return;
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION),7);
    }
    private String name(Uri doc){
        try(Cursor c=getContentResolver().query(doc,new String[]{Document.COLUMN_DISPLAY_NAME},null,null,null)){
            if(c!=null && c.moveToFirst())return c.getString(0);
        }
        throw new IllegalStateException();
    }
    private JSONObject scan(Uri tree) throws Exception {
        String root=DocumentsContract.getTreeDocumentId(tree);
        JSONObject result=new JSONObject().put("tree",tree.toString()).put("title",name(DocumentsContract.buildDocumentUriUsingTree(tree,root)));
        ArrayDeque<String> todo=new ArrayDeque<>(); todo.add(root);
        Set<String> seen=new HashSet<>(); String xp="",ons="",ren="";
        while(!todo.isEmpty()){
            String id=todo.removeFirst(); if(!seen.add(id))continue;
            Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,id);
            try(Cursor c=getContentResolver().query(children,new String[]{Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE},null,null,null)){
                if(c==null)throw new IllegalStateException();
                while(c.moveToNext()){
                    String child=c.getString(0), file=c.getString(1).toLowerCase(Locale.ROOT);
                    if(Document.MIME_TYPE_DIR.equals(c.getString(2))){todo.add(child);continue;}
                    String uri=DocumentsContract.buildDocumentUriUsingTree(tree,child).toString();
                    if(file.endsWith(".xp3") && (xp.isEmpty()||file.equals("data.xp3")))xp=uri;
                    if(file.equals("nscript.dat"))ons=uri;
                    if(file.endsWith(".rpa"))ren=uri;
                }
            }
        }
        return result.put("engine",!xp.isEmpty()?"吉里吉里":!ons.isEmpty()?"ONScripter":!ren.isEmpty()?"Ren’Py":"待识别")
            .put("entry",xp);
    }
    protected void onActivityResult(int request,int status,Intent data){
        super.onActivityResult(request,status,data);
        if(request!=7||status!=RESULT_OK||data==null||data.getData()==null)return;
        Uri tree=data.getData();
        for(int i=0;i<games.length();i++)if(tree.toString().equals(games.optJSONObject(i).optString("tree"))){show(games.optJSONObject(i));return;}
        scanning=true; home();
        new Thread(()->{
            try{
                getContentResolver().takePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION);
                JSONObject item=scan(tree);
                runOnUiThread(()->{if(isDestroyed())return; scanning=false; games.put(item); save(); show(item);});
            }catch(Exception ex){
                runOnUiThread(()->{if(isDestroyed())return; scanning=false; home(); message("读取失败","请重新选择可访问的本地游戏目录。");});
            }
        }).start();
    }
    private void save(){getPreferences(0).edit().putString("games",games.toString()).apply();}
    private void message(String title,String text){new AlertDialog.Builder(this).setTitle(title).setMessage(text).setPositiveButton("知道了",null).show();}
    private void show(JSONObject game){
        begin(true); action(page,"‹  返回游戏库",this::home,false); gap(28);
        label(page,"作品详情",14,ROSE,true); label(page,game.optString("title"),30,INK,true); gap(14);
        label(page,"识别结果    "+game.optString("engine"),17,MUTED,false); gap(22);
        if(!game.optString("entry").isEmpty())action(page,"▶  开始游戏",()->launch(game),true);
        else label(page,"本版可尝试启动含 XP3 的作品。请检查是否选中了已解压游戏的完整目录。",15,MUTED,false);
        gap(18); action(page,"从游戏库移除",()->new AlertDialog.Builder(this).setTitle("移除这部作品？")
            .setMessage("只移除游戏库记录，原文件与存档会保留。").setNegativeButton("保留",null)
            .setPositiveButton("移除",(d,w)->{
                for(int i=0;i<games.length();i++)if(games.optJSONObject(i)==game){games.remove(i);break;}
                save(); try{getContentResolver().releasePersistableUriPermission(Uri.parse(game.optString("tree")),Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(SecurityException ignored){}
                home();
            }).show(),false);
    }
    private void launch(JSONObject game){
        Uri entry = Uri.parse(game.optString("entry"));
        if (!"com.android.externalstorage.documents".equals(entry.getAuthority()) ||
                !DocumentsContract.getDocumentId(entry).startsWith("primary:")) {
            message("请选择手机内部存储", "请从手机内部共享存储重新导入完整游戏目录。");
            return;
        }
        if (checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            pendingEntry = entry;
            requestPermissions(new String[]{android.Manifest.permission.READ_EXTERNAL_STORAGE,
                    android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, 8);
            return;
        }
        play(entry);
    }

    private Uri pendingEntry;

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request != 8) return;
        Uri entry = pendingEntry;
        pendingEntry = null;
        if (checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            message("需要文件访问权限", "内置引擎需要读取游戏资源并在游戏目录保存进度。请在系统设置中为 GalBox 允许文件访问后重试。");
        } else if (entry != null) {
            play(entry);
        }
    }

    private void play(Uri entry) {
        startActivity(new Intent(this, GameActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("entry", entry));
    }
    @Override public void onBackPressed(){if(detail)home();else super.onBackPressed();}
}
