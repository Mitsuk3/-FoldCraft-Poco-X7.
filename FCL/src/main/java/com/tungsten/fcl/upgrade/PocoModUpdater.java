package com.tungsten.fcl.upgrade;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Toast;
import com.tungsten.fcl.activity.JVMActivity;
import com.tungsten.fcl.setting.Profile;
import com.tungsten.fcl.setting.Profiles;
import com.tungsten.fclcore.game.Version;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.lang.ref.WeakReference;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.jar.JarFile;
import java.util.jar.JarEntry;
import javax.net.ssl.HttpsURLConnection;

/** Foreground-only release checks; consent before replacing a game mod. */
public final class PocoModUpdater {
    private static final String REPO="https://github.com/Mitsuk3/-FoldCraft-Poco-X7.";
    private static final String API="https://api.github.com/repos/Mitsuk3/-FoldCraft-Poco-X7./releases?per_page=50";
    private static final long MAX=128L*1024*1024;
    private static final Handler UI=new Handler(Looper.getMainLooper());
    private static final AtomicBoolean checking=new AtomicBoolean(), installing=new AtomicBoolean();
    private static WeakReference<Activity> owner=new WeakReference<>(null);
    private static AlertDialog notice;
    private static final Map<String,Long> deferred=new HashMap<>();
    private static final Runnable poll=new Runnable(){public void run(){
        Activity a=owner.get();if(a==null||a.isFinishing()||a.isDestroyed())return;
        if(a.hasWindowFocus()&&!JVMActivity.isGameRunning()&&!installing.get())check(a);
        UI.postDelayed(this,120000);
    }};
    private PocoModUpdater(){}
    public static boolean isInstalling(){
        return installing.get();}
    public static void start(Activity a){
        if(owner.get()!=a)deferred.clear();
        owner=new WeakReference<>(a);UI.removeCallbacks(poll);UI.postDelayed(poll,3500);
    }
    public static void stop(Activity a){
        if(owner.get()==a){
            owner.clear();UI.removeCallbacks(poll);
            if(notice!=null){
                notice.dismiss();notice=null;
            }
            }
    }
    private static boolean active(Activity a){
        return owner.get()==a&&!a.isFinishing()&&!a.isDestroyed();}
    private static class Release {
        final String version,name,url,digest; final long size;
        Release(String v,String n,String u,String d,long s){
            version=v;name=n;url=u;digest=d;size=s;}
    }
    private static class Local {
        final File file,dir;final String version,id;
        Local(File f,File d,String v,String i){
            file=f;dir=d;version=v;id=i;}
    }
    private static String metadata(File f)throws Exception{
        try(JarFile jar=new JarFile(f)){
            JarEntry e=jar.getJarEntry("META-INF/mods.toml");
            if(e==null||e.getSize()<0||e.getSize()>65536)return null;
            try(InputStream in=jar.getInputStream(e)){
                return PocoModUpdatePolicy.versionFromToml(new String(read(in,65536),StandardCharsets.UTF_8));
            }
        }
    }
    private static byte[] read(InputStream in,int max)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[8192];int n;
        while((n=in.read(b))!=-1){
            if(out.size()+n>max)throw new IOException("Resposta excessiva.");out.write(b,0,n);}
        return out.toByteArray();
    }
    private static HttpsURLConnection connect(String url)throws IOException{
        HttpsURLConnection c=(HttpsURLConnection)new URL(url).openConnection();
        c.setConnectTimeout(15000);c.setReadTimeout(30000);c.setInstanceFollowRedirects(false);
        c.setRequestProperty("User-Agent","FoldCraft-ModUpdater/0.18");
        return c;
    }
    private static Release latest()throws Exception{
        HttpsURLConnection c=connect(API);
        try{
            c.setRequestProperty("Accept","application/vnd.github+json");
            if(c.getResponseCode()!=200)throw new IOException("Catálogo indisponível.");
            JSONArray releases;
            try(InputStream in=c.getInputStream()){
                releases=new JSONArray(new String(read(in,2*1024*1024),StandardCharsets.UTF_8));}
            Release best=null;
            for(int i=0;i<releases.length();i++){
                JSONObject r=releases.optJSONObject(i);if(r==null||r.optBoolean("draft")||r.optBoolean("prerelease"))continue;
                String tag=r.optString("tag_name");if(!tag.startsWith("jojo-v"))continue;
                String v=tag.substring(6);if(!PocoModUpdatePolicy.validVersion(v))continue;
                JSONArray assets=r.optJSONArray("assets");if(assets==null)continue;
                for(int j=0;j<assets.length();j++){
                    JSONObject a=assets.optJSONObject(j);if(a==null)continue;
                    String n=a.optString("name"),d=a.optString("digest");
                    long size=a.optLong("size");String url=REPO+"/releases/download/"+tag+"/"+n;
                    if(!PocoModUpdatePolicy.acceptedAsset(v,n)||!PocoModUpdatePolicy.validDigest(d)||size<=0||size>MAX
                            ||!url.equals(a.optString("browser_download_url")))continue;
                    if(best==null||PocoModUpdatePolicy.compare(v,best.version)>0)
                        best=new Release(v,n,url,d.substring(7).toLowerCase(Locale.ROOT),size);
                }
            }
            return best;
        }finally{
            c.disconnect();}
    }
    private static Local find(Profile profile,String id)throws Exception{
        if(id==null||!profile.getRepository().hasVersion(id))return null;
        Version v=profile.getRepository().getVersion(id).resolve(profile.getRepository());
        if(!"1.15.2".equals(profile.getRepository().getGameVersion(id).orElse(""))
                ||v.getLibraries().stream().noneMatch(l->l.getName().startsWith("net.minecraftforge:forge:")))return null;
        File dir=profile.getRepository().getRunDirectory(id).getCanonicalFile();
        File mods=new File(dir,"mods");
        if(!mods.isDirectory()||Files.isSymbolicLink(mods.toPath()))return null;
        List<File> files=new ArrayList<>();
        for(File folder:new File[]{mods,new File(mods,"1.15.2")}){
            if(!folder.isDirectory())continue;
            if(Files.isSymbolicLink(folder.toPath()))return null;
            File[] jars=folder.listFiles(f->f.isFile()&&f.getName().toLowerCase(Locale.ROOT).endsWith(".jar"));
            if(jars==null)return null;
            files.addAll(Arrays.asList(jars));
        }
        Local result=null;
        for(File jar:files){
            if(Files.isSymbolicLink(jar.toPath()))return null;
            String ver=metadata(jar);
            if(ver==null)continue;
            if(result!=null)return null; // refuse duplicate active copies
            result=new Local(jar.getCanonicalFile(),dir,ver,id);
        }
        return result;
    }
    private static void check(Activity a){
        if(notice!=null&&notice.isShowing()||!checking.compareAndSet(false,true))return;
        Profile profile=Profiles.getSelectedProfile();String id=Profiles.getSelectedVersion();
        new Thread(()->{
            try{
                if(profile==null)return;
                Local local=find(profile,id);
                if(local==null)return;
                Release r=latest();
                if(r==null||PocoModUpdatePolicy.compare(r.version,local.version)<=0)return;
                UI.post(()->{
                    if(!active(a)||!a.hasWindowFocus()||JVMActivity.isGameRunning()||installing.get()
                            ||Profiles.getSelectedProfile()!=profile||!Objects.equals(Profiles.getSelectedVersion(),local.id))return;
                    String key=local.file.getPath()+":"+r.version;
                    if(deferred.getOrDefault(key,0L)>SystemClock.elapsedRealtime()||notice!=null&&notice.isShowing())return;
                    notice=new AlertDialog.Builder(a).setTitle("Nova atualização de mod disponível")
                        .setMessage("JoJo Bizarre Survival — Forge 1.15.2\n\nInstalado: "+local.version+"\nDisponível: "+r.version+
                            "\nInstalação: "+local.id+"\nDownload: "+String.format(Locale.US,"%.1f",r.size/1048576.0)+" MiB\n\nSomente o JAR será substituído. Será criada uma cópia de segurança. Se a pasta mods for compartilhada, outras versões que a utilizam também receberão a atualização.")
                        .setPositiveButton("Baixar e atualizar",(d,w)->install(a,profile,local,r))
                        .setNegativeButton("Mais tarde",(d,w)->deferred.put(key,SystemClock.elapsedRealtime()+1800000))
                        .create();
                    notice.setOnCancelListener(d->deferred.put(key,SystemClock.elapsedRealtime()+1800000));
                    notice.setOnDismissListener(d->notice=null);notice.show();
                });
            }catch(Exception e){
                android.util.Log.w("PocoModUpdater","Mod check unavailable",e);
            } finally{
                checking.set(false);}
        },"FoldModCheck").start();
    }
    private static HttpsURLConnection assetConnection(String url)throws Exception{
        for(int i=0;i<5;i++){
            URL u=new URL(url);String host=u.getHost().toLowerCase(Locale.ROOT);
            if(!"https".equals(u.getProtocol())||u.getUserInfo()!=null||!(host.equals("github.com")||host.equals("release-assets.githubusercontent.com")||host.equals("objects.githubusercontent.com")))throw new IOException("Destino de download inválido.");
            HttpsURLConnection c=connect(url);int status=c.getResponseCode();
            if(status==200)return c;
            String location=c.getHeaderField("Location");c.disconnect();
            if(status<300||status>=400||location==null)throw new IOException("Download indisponível: "+status);
            url=new URL(u,location).toString();
        }
        throw new IOException("Redirecionamentos excessivos.");
    }
    private static String hex(byte[] b){
        StringBuilder s=new StringBuilder();for(byte v:b)s.append(String.format(Locale.ROOT,"%02x",v&255));return s.toString();}
    private static String digest(File f)throws Exception{
        MessageDigest md=MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(f)){
            byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)md.update(b,0,n);
        }
        return hex(md.digest());
    }
    private static void install(Activity a,Profile profile,Local local,Release r){
        if(!active(a)||JVMActivity.isGameRunning()||!installing.compareAndSet(false,true))return;
        ProgressDialog progress=new ProgressDialog(a);progress.setTitle("Atualizando JoJo Bizarre Survival");progress.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);progress.setMax(100);progress.setCancelable(false);progress.show();
        new Thread(()->{
            File temp=null;String error=null;
            try{
                Local current=find(profile,local.id);
                if(current==null||!current.file.equals(local.file)||!current.version.equals(local.version))throw new IOException("A instalação mudou; consulte novamente.");
                String oldHash=digest(local.file);
                if(local.dir.getUsableSpace()<r.size+local.file.length()+16L*1048576)throw new IOException("Espaço insuficiente para download e backup.");
                temp=File.createTempFile(".fold-mod-",".tmp",local.file.getParentFile());
                MessageDigest hash=MessageDigest.getInstance("SHA-256");HttpsURLConnection c=assetConnection(r.url);
                try(InputStream in=c.getInputStream();FileOutputStream out=new FileOutputStream(temp)){
                    byte[] b=new byte[65536];int n;long total=0;int last=-1;
                    while((n=in.read(b))!=-1){
                        total+=n;if(total>r.size)throw new IOException("Tamanho divergente.");hash.update(b,0,n);out.write(b,0,n);int p=(int)(total*100/r.size);if(p!=last){
                        last=p;UI.post(()->{
                        if(active(a))progress.setProgress(p);});
                    }
                    }
                    out.getFD().sync();
                    if(total!=r.size||!hex(hash.digest()).equals(r.digest))throw new IOException("SHA-256 ou tamanho divergente.");
                }finally{
                    c.disconnect();}
                if(!r.version.equals(metadata(temp)))throw new IOException("JAR não corresponde ao mod e versão anunciados.");
                if(JVMActivity.isGameRunning()||!active(a)||!Objects.equals(Profiles.getSelectedVersion(),local.id)||Profiles.getSelectedProfile()!=profile)throw new IOException("Feche o jogo e mantenha a instalação selecionada.");
                current=find(profile,local.id);
                if(current==null||!current.file.equals(local.file)||!oldHash.equals(digest(local.file)))throw new IOException("Mod alterado durante o download.");
                File backups=new File(local.dir,".fold-mod-backups");
                if(!backups.isDirectory()&&!backups.mkdirs())throw new IOException("Não foi possível criar backup.");
                if(Files.isSymbolicLink(backups.toPath()))throw new IOException("Pasta de backup inválida.");
                File backup=new File(backups,"jojomod-"+local.version+"-"+UUID.randomUUID()+".jar");
                Files.copy(local.file.toPath(),backup.toPath());
                if(!oldHash.equals(digest(backup)))throw new IOException("Backup não conferiu.");
                // Keep the original filename to avoid ever leaving two active copies.
                Files.move(temp.toPath(),local.file.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            }catch(Exception e){
                error=e.getMessage()==null?"Falha ao atualizar o mod.":e.getMessage();
            } finally{
                if(temp!=null)temp.delete();installing.set(false);}
            String failure=error;UI.post(()->{
                if(!a.isFinishing()&&!a.isDestroyed()){
                progress.dismiss();new AlertDialog.Builder(a)
                .setTitle(failure==null?"Mod atualizado":"Atualização não concluída")
                .setMessage(failure==null?"JoJo Bizarre Survival "+r.version+" instalado. Backup em .fold-mod-backups. Inicie o Minecraft normalmente.":failure)
                .setPositiveButton("OK",null).show();
                }});
        },"FoldModInstall").start();
    }
}
