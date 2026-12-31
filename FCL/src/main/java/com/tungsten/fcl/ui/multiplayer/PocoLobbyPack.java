package com.tungsten.fcl.ui.multiplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.util.Base64;
import android.widget.Toast;
import com.tungsten.fcl.setting.Profile;
import com.tungsten.fcl.setting.Profiles;
import com.tungsten.fcl.game.FCLGameRepository;
import com.tungsten.fclcore.game.Library;
import com.tungsten.fclcore.game.Version;
import org.json.*;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.*;
import javax.net.ssl.HttpsURLConnection;

/** Temporary authenticated room pack relay. Never exports saves, accounts or configs. */
final class PocoLobbyPack {
    private static final String URL_BASE="https://mitsuk3-foldcraft-lobby.mitsuk3-starling.workers.dev/v1/lobby/";
    /** Limite do pacote da sala (o serviço da sala precisa aceitar o mesmo limite). */
    private static final long MAX=900L*1048576;
    /** Limite do serviço da sala antes da versão que aceita 900 MB e qualquer versão do jogo. */
    private static final long OLD_SERVICE_MAX=96L*1048576;
    private static final int MAX_MODS=1000;
    /** Carregadores de mods reconhecidos, na ordem em que são procurados na instalação. */
    private static final com.tungsten.fclcore.download.LibraryAnalyzer.LibraryType[] LOADERS={
            com.tungsten.fclcore.download.LibraryAnalyzer.LibraryType.NEO_FORGE,
            com.tungsten.fclcore.download.LibraryAnalyzer.LibraryType.FORGE,
            com.tungsten.fclcore.download.LibraryAnalyzer.LibraryType.CLEANROOM,
            com.tungsten.fclcore.download.LibraryAnalyzer.LibraryType.QUILT,
            com.tungsten.fclcore.download.LibraryAnalyzer.LibraryType.FABRIC,
            com.tungsten.fclcore.download.LibraryAnalyzer.LibraryType.LEGACY_FABRIC,
            com.tungsten.fclcore.download.LibraryAnalyzer.LibraryType.LITELOADER};
    private static final Set<String> LOADER_IDS=new HashSet<>(Arrays.asList("neoforge","forge","cleanroom","quilt","fabric","legacyfabric","liteloader"));
    /** Pedaço do formato antigo (base64 em JSON) e do formato binário do serviço novo. */
    private static final int CHUNK=524288, BIN_CHUNK=1048576;
    /** Partes enviadas/baixadas ao mesmo tempo: cada pedido espera a ida e volta até o serviço da sala. */
    private static final int PARALLEL=6;
    private static final int ATTEMPTS=4;
    /** Mods gravados sem recompressão; o deslocamento de cada um vai no manifesto. */
    private static final String LAYOUT="stored-v1";
    private static final AtomicBoolean uploading=new AtomicBoolean(), downloading=new AtomicBoolean();
    private PocoLobbyPack(){}

    private static final class HttpStatus extends IOException {
        final int status;
        HttpStatus(int status){
            super("Pacote da sala indisponível (HTTP "+status+").");this.status=status;}
        boolean retryable(){
            return status==408||status==429||status>=500;}
    }

    private interface Part {
        void run(int index) throws Exception;
    }

    /**
     * Roda as partes em paralelo, repetindo cada uma algumas vezes em falhas de rede.
     * Para na primeira falha definitiva (recusa do serviço, pacote trocado).
     */
    private static final class Cancelled extends IOException {
        Cancelled(){
            super("Cancelado.");}
    }

    private static void checkCancel(AstraTransferDialog d)throws Cancelled{
        if(d!=null&&d.cancelled())throw new Cancelled();
    }

    private static void parallel(List<Integer> indexes,Part part,AstraTransferDialog d)throws Exception{
        if(indexes.isEmpty())return;
        ExecutorService pool=Executors.newFixedThreadPool(Math.min(PARALLEL,indexes.size()));
        AtomicReference<Exception> failure=new AtomicReference<>();
        try{
            List<Future<?>> jobs=new ArrayList<>(indexes.size());
            for(int index:indexes)jobs.add(pool.submit(()->{
                Exception last=null;
                for(int attempt=0;attempt<ATTEMPTS;attempt++){
                    if(failure.get()!=null||Thread.currentThread().isInterrupted())return null;
                    if(d!=null&&d.cancelled()){
                        failure.compareAndSet(null,new Cancelled());return null;}
                    try{
                        part.run(index);return null;
                    }catch(Cancelled e){
                        last=e;break;
                    }catch(HttpStatus e){
                        last=e;if(!e.retryable())break;
                    }catch(IOException e){
                        last=e;
                    }catch(Exception e){
                        last=e;break;
                    }
                    if(attempt+1<ATTEMPTS)Thread.sleep(500L<<attempt);
                }
                failure.compareAndSet(null,last);
                return null;
            }));
            for(Future<?> job:jobs){
                try{
                    job.get();
                }catch(ExecutionException e){
                    Throwable cause=e.getCause();
                    failure.compareAndSet(null,cause instanceof Exception?(Exception)cause:new IOException(cause));
                }
                if(failure.get()!=null)break;
            }
        }catch(InterruptedException e){
            Thread.currentThread().interrupt();
            failure.compareAndSet(null,new IOException("Transferência interrompida.",e));
        }finally{
            pool.shutdownNow();
        }
        if(failure.get()!=null)throw failure.get();
    }

    /** Conta e resume (SHA-256) tudo o que passa, para saber o deslocamento de cada mod no ZIP. */
    private static final class CountingOutput extends FilterOutputStream {
        long count;final MessageDigest digest;
        CountingOutput(OutputStream out)throws Exception{
            super(out);digest=MessageDigest.getInstance("SHA-256");}
        @Override public void write(int b)throws IOException{
            out.write(b);digest.update((byte)b);count++;}
        @Override public void write(byte[] b,int off,int len)throws IOException{
            out.write(b,off,len);digest.update(b,off,len);count+=len;}
    }
    private static boolean alive(Activity a){
        return !a.isFinishing()&&!a.isDestroyed();}
    private static void toast(Activity a,String s){
        if(alive(a))Toast.makeText(a,s,Toast.LENGTH_LONG).show();}
    private static JSONObject auth(String code,String member)throws Exception{
        return new JSONObject().put("code",code).put("member",member);}
    private static JSONObject request(String op,JSONObject body)throws Exception{
        HttpsURLConnection c=(HttpsURLConnection)new URL(URL_BASE+op).openConnection();
        try{
            c.setConnectTimeout(15000);c.setReadTimeout(45000);c.setInstanceFollowRedirects(false);
            c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");
            byte[] bytes=body.toString().getBytes(StandardCharsets.UTF_8);c.setFixedLengthStreamingMode(bytes.length);
            try(OutputStream o=c.getOutputStream()){
                o.write(bytes);}
            int status=c.getResponseCode();
            if(status!=200)throw new HttpStatus(status);
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buf=new byte[8192];int n;
                while((n=in.read(buf))!=-1){
                    if(out.size()+n>800000)throw new IOException("Resposta excessiva.");out.write(buf,0,n);}
                return new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
            }
        }finally{
            c.disconnect();}
    }
    /** Envia um pedaço em binário (serviço novo): sem base64 nem JSON, 25% menos dados. */
    private static void putBinary(String code,String member,String generation,int index,byte[] data)throws Exception{
        HttpsURLConnection c=(HttpsURLConnection)new URL(URL_BASE+"pack-put-bin").openConnection();
        try{
            c.setConnectTimeout(15000);c.setReadTimeout(60000);c.setInstanceFollowRedirects(false);
            c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/octet-stream");
            c.setRequestProperty("X-Astra-Part",code+"."+member+"."+generation+"."+index);
            c.setFixedLengthStreamingMode(data.length);
            try(OutputStream o=c.getOutputStream()){
                o.write(data);}
            int status=c.getResponseCode();
            if(status!=200)throw new HttpStatus(status);
            try(InputStream in=c.getInputStream()){
                PocoBoundedInput.readAtMost(in,4096);}
        }finally{
            c.disconnect();}
    }

    /** Baixa um pedaço em binário (serviço novo, também para pacotes do formato antigo). */
    private static byte[] getBinary(JSONObject body,int expected)throws Exception{
        HttpsURLConnection c=(HttpsURLConnection)new URL(URL_BASE+"pack-get-bin").openConnection();
        try{
            c.setConnectTimeout(15000);c.setReadTimeout(60000);c.setInstanceFollowRedirects(false);
            c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");
            c.setRequestProperty("Accept-Encoding","identity");
            byte[] bytes=body.toString().getBytes(StandardCharsets.UTF_8);c.setFixedLengthStreamingMode(bytes.length);
            try(OutputStream o=c.getOutputStream()){
                o.write(bytes);}
            int status=c.getResponseCode();
            if(status!=200)throw new HttpStatus(status);
            byte[] data;
            try(InputStream in=new BufferedInputStream(c.getInputStream(),65536)){
                data=PocoBoundedInput.readAtMost(in,expected);
                if(in.read()!=-1)throw new IOException("Parte inválida.");
            }
            if(data.length!=expected)throw new IOException("Parte inválida.");
            return data;
        }finally{
            c.disconnect();}
    }

    private static boolean validChunk(int chunk){
        return chunk==CHUNK||chunk==BIN_CHUNK;
    }

    /** SHA-256 e CRC de cada mod, guardados por nome, tamanho e data, para não reler o que não mudou. */
    private static final class HashCache {
        private final File file;
        private final JSONObject data;
        private boolean changed;
        HashCache(Activity a){
            file=new File(a.getCacheDir(),"astra-mod-hashes.json");
            JSONObject loaded=new JSONObject();
            try{
                if(file.isFile()&&file.length()<4L*1048576){
                    try(InputStream in=new FileInputStream(file);ByteArrayOutputStream out=new ByteArrayOutputStream()){
                        byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
                        loaded=new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));}
                }
            }catch(Exception ignored){}
            data=loaded;
        }
        private static String key(File f){
            return f.getAbsolutePath();}
        String[] get(File f){
            JSONObject e=data.optJSONObject(key(f));
            if(e==null||e.optLong("size",-1)!=f.length()||e.optLong("time",-1)!=f.lastModified())return null;
            String sha=e.optString("sha");long crc=e.optLong("crc",-1);
            return sha.matches("[0-9a-f]{64}")&&crc>=0?new String[]{sha,String.valueOf(crc)}:null;
        }
        void put(File f,String sha,long crc){
            try{
                data.put(key(f),new JSONObject().put("size",f.length()).put("time",f.lastModified()).put("sha",sha).put("crc",crc));changed=true;
            }catch(Exception ignored){}
        }
        void clear(){
            file.delete();}
        void save(){
            if(!changed)return;
            try{
                Files.write(file.toPath(),data.toString().getBytes(StandardCharsets.UTF_8));
            }catch(Exception ignored){}
        }
    }
    static void publish(Activity a,String code,String member){
        if(!uploading.compareAndSet(false,true)){
            toast(a,"Já existe um envio em andamento.");return;}
        Profile profile=Profiles.getSelectedProfile();String id=Profiles.getSelectedVersion();
        AstraTransferDialog d=new AstraTransferDialog(a,"Disponibilizando mods",null);
        new Thread(()->{
            File file=null;String error=null;boolean published=false;
            try{
                if(profile==null||id==null)throw new IOException("Selecione uma versão Forge.");
                FCLGameRepository repo=profile.getRepository();
                String[] installed=installation(repo,id);
                String mc=installed[0],loader=installed[1],loaderVersion=installed[2];
                if(loader.isEmpty())throw new IOException("Esta instalação não tem Forge, NeoForge, Fabric ou Quilt. Selecione uma versão com mods.");
                File dir=new File(repo.getRunDirectory(id),"mods");
                File[] mods=dir.listFiles(f->f.isFile()&&f.getName().toLowerCase(Locale.ROOT).endsWith(".jar")&&!AstraOwnMods.own(f.getName()));
                if(dir.exists()&&mods==null)throw new IOException("Não foi possível ler mods.");
                if(mods==null)mods=new File[0];if(mods.length>MAX_MODS)throw new IOException("Mais de "+MAX_MODS+" mods.");
                Arrays.sort(mods,Comparator.comparing(File::getName));
                long size=0;
                for(File mod:mods){
                    if(Files.isSymbolicLink(mod.toPath())||!mod.getName().matches("[A-Za-z0-9._ +()\\-]{1,200}"))throw new IOException("Nome de mod incompatível: "+mod.getName());
                    if(mod.length()>MAX-size)throw new IOException("Os mods passam de 900 MB.");size+=mod.length();
                }
                JSONObject mcManifest=new JSONObject().put("version",mc).put("modLoaders",new JSONArray().put(new JSONObject().put("id",loader+"-"+loaderVersion).put("primary",true)));
                JSONObject manifest=new JSONObject().put("manifestType","minecraftModpack").put("manifestVersion",1).put("name","Fold Sala "+code).put("version","1.0").put("author","Anfitriao").put("minecraft",mcManifest).put("files",new JSONArray()).put("overrides","overrides");
                // Primeira leitura: SHA-256 e CRC de cada mod (o ZIP sem recompressão precisa do CRC antes).
                // Mods que não mudaram desde o último envio vêm do cache, sem reler o arquivo.
                byte[] buf=new byte[262144];
                String[] hashes=new String[mods.length];long[] crcs=new long[mods.length];
                HashCache cache=new HashCache(a);
                long checked=0;
                d.stage("Conferindo os mods",0,size);
                for(int i=0;i<mods.length;i++){
                    checkCancel(d);
                    String[] known=cache.get(mods[i]);
                    if(known!=null){
                        hashes[i]=known[0];crcs[i]=Long.parseLong(known[1]);
                    }else{
                        MessageDigest hash=MessageDigest.getInstance("SHA-256");CRC32 crc=new CRC32();
                        try(InputStream in=new FileInputStream(mods[i])){
                            int n;while((n=in.read(buf))!=-1){
                                hash.update(buf,0,n);crc.update(buf,0,n);checked+=n;d.progress(checked,size);}
                        }
                        hashes[i]=PocoHostSync.sha(hash.digest());crcs[i]=crc.getValue();
                        cache.put(mods[i],hashes[i],crcs[i]);
                        continue;
                    }
                    checked+=mods[i].length();d.progress(checked,size);
                }
                cache.save();
                published=unchanged(code,member,mc,loader,loaderVersion,mods,hashes);
                if(!published){
                d.stage("Montando o pacote",0,size);
                JSONArray list=new JSONArray();
                file=File.createTempFile("fold-sala-",".zip",a.getCacheDir());
                CountingOutput counter=new CountingOutput(new BufferedOutputStream(new FileOutputStream(file),262144));
                long[] headers=new long[mods.length],offsets=new long[mods.length];
                try(ZipOutputStream zip=new ZipOutputStream(counter)){
                    zip.putNextEntry(new ZipEntry("manifest.json"));zip.write(manifest.toString().getBytes(StandardCharsets.UTF_8));zip.closeEntry();
                    long all=0;
                    for(int i=0;i<mods.length;i++){
                        File mod=mods[i];long length=mod.length();
                        ZipEntry entry=new ZipEntry("overrides/mods/"+mod.getName());
                        // Mods já são JARs comprimidos: gravar sem recomprimir poupa CPU e deixa o mod num trecho contínuo
                        entry.setMethod(ZipEntry.STORED);entry.setSize(length);entry.setCompressedSize(length);entry.setCrc(crcs[i]);
                        headers[i]=counter.count;
                        zip.putNextEntry(entry);
                        long offset=counter.count;offsets[i]=offset;
                        long written=0;
                        try(InputStream in=new FileInputStream(mod)){
                            int n;while((n=in.read(buf))!=-1){
                                checkCancel(d);
                                written+=n;all+=n;if(all>MAX||written>length)throw new IOException("Pacote supera limite.");zip.write(buf,0,n);d.progress(all,size);}
                        }
                        try{
                            // O ZIP confere o CRC de cada mod gravado; se não bater, o arquivo mudou
                            zip.closeEntry();
                        }catch(ZipException changed){
                            cache.clear();
                            throw new IOException("O mod mudou durante o envio: "+mod.getName()+". Tente de novo.");
                        }
                        if(written!=length)throw new IOException("O mod mudou durante o envio: "+mod.getName());
                        list.put(new JSONObject().put("name",mod.getName()).put("bytes",written).put("sha256",hashes[i]).put("offset",offset));
                    }
                }
                if(file.length()>MAX)throw new IOException("O pacote passa de 900 MB.");
                if(file.length()!=counter.count)throw new IOException("Pacote gravado incompleto.");
                JSONObject m=new JSONObject().put("minecraft",mc).put("loader",loader).put("loaderVersion",loaderVersion).put("address","lobby").put("bytes",file.length()).put("sha256",PocoHostSync.sha(counter.digest.digest())).put("mods",list);
                try{
                    verifyOffsets(file,mods,headers,offsets);m.put("layout",LAYOUT);
                }catch(IOException layout){
                    // Sem deslocamentos confiáveis, os convidados baixam o pacote inteiro (como antes)
                    for(int i=0;i<list.length();i++)list.getJSONObject(i).remove("offset");
                }
                // Versões antigas do app só entendem o campo "forge"
                if("forge".equals(loader))m.put("forge",loaderVersion);
                d.stage("Conferindo o pacote");
                validateArchive(file,m);
                JSONObject begin;
                try{
                    begin=request("pack-begin",auth(code,member).put("manifest",m).put("binary",true));
                }catch(HttpStatus e){
                    boolean oldRules=file.length()>OLD_SERVICE_MAX||!"1.15.2".equals(mc)||!"forge".equals(loader)||!loaderVersion.matches("31\\.[0-9]+\\.[0-9]+")||mods.length>500;
                    if(e.status==400&&oldRules)throw new IOException("O serviço da sala ainda está na versão antiga, que só aceita Forge 1.15.2 e até 96 MB. Ele precisa ser atualizado para aceitar este pacote.");
                    if(e.status==503)throw new IOException("A sala está sem espaço para pacotes agora. Tente de novo mais tarde.");
                    throw e;
                }
                String generation=begin.getString("generation");int chunk=begin.getInt("chunk");
                boolean binary=begin.optBoolean("binary")&&chunk==BIN_CHUNK;
                if(!validChunk(chunk)||(!binary&&chunk!=CHUNK))throw new IOException("Protocolo incompatível.");
                long length=file.length();File pack=file;AtomicLong sent=new AtomicLong();
                d.stage("Enviando aos convidados",0,length);
                parallel(PocoPackRanges.all(length,chunk),index->{
                    int requested=PocoPackRanges.chunkLength(length,chunk,index);
                    byte[] data=new byte[requested];
                    try(RandomAccessFile in=new RandomAccessFile(pack,"r")){
                        in.seek((long)index*chunk);in.readFully(data);}
                    if(binary)putBinary(code,member,generation,index,data);
                    else request("pack-put",auth(code,member).put("generation",generation).put("index",index).put("data",Base64.encodeToString(data,Base64.NO_WRAP)));
                    d.progress(sent.addAndGet(requested),length);
                },d);
                d.stage("Finalizando");
                request("pack-finish",auth(code,member).put("generation",generation));
                }
            }catch(Exception e){
                error=e instanceof Cancelled?null:e.getMessage()==null?"Falha no envio.":e.getMessage();
            } finally{
                if(file!=null)file.delete();uploading.set(false);}
            String failure=error;boolean already=published;a.runOnUiThread(()->{
                if(alive(a)){
                d.dismiss();toast(a,failure!=null?failure:d.cancelled()?"Envio cancelado.":already?"Os mods já estavam disponíveis na sala; nada precisou ser enviado.":"Pacote disponível na sala por até 6 horas.");
            }
            });
        },"PocoLobbyPackUpload").start();
    }
    /** Confere que cada deslocamento aponta logo depois do cabeçalho local do mod certo no ZIP. */
    private static void verifyOffsets(File file,File[] mods,long[] headers,long[] offsets)throws IOException{
        try(RandomAccessFile in=new RandomAccessFile(file,"r")){
            byte[] head=new byte[30];
            for(int i=0;i<mods.length;i++){
                byte[] name=("overrides/mods/"+mods[i].getName()).getBytes(StandardCharsets.UTF_8);
                in.seek(headers[i]);in.readFully(head);
                int nameLength=(head[26]&255)|(head[27]&255)<<8,extra=(head[28]&255)|(head[29]&255)<<8;
                boolean signature=head[0]==0x50&&head[1]==0x4b&&head[2]==3&&head[3]==4;
                byte[] stored=new byte[nameLength];in.readFully(stored);
                if(!signature||!Arrays.equals(stored,name)||headers[i]+30+nameLength+extra!=offsets[i])
                    throw new IOException("Pacote com estrutura inesperada.");
            }
        }
    }

    /** O pacote já publicado na sala tem exatamente estes mods? Então não há o que enviar de novo. */
    private static boolean unchanged(String code,String member,String mc,String loader,String loaderVersion,File[] mods,String[] hashes){
        try{
            JSONObject info=request("pack-info",auth(code,member));
            JSONObject m=info.getJSONObject("manifest");
            Map<String,String> remote=validate(m);
            String[] packed=loaderOf(m);
            if(!validChunk(info.getInt("chunk"))||!mc.equals(m.getString("minecraft"))||!loader.equals(packed[0])||!loaderVersion.equals(packed[1]))return false;
            if(remote.size()!=mods.length)return false;
            for(int i=0;i<mods.length;i++)if(!hashes[i].equals(remote.get(mods[i].getName())))return false;
            return true;
        }catch(Exception e){
            return false;
        }
    }

    /**
     * Trechos (deslocamento, tamanho) dos mods que faltam ou mudaram no convidado, ou null quando
     * o pacote não tem o formato com deslocamentos (anfitrião com versão antiga) ou é melhor baixar tudo.
     */
    private static Map<String,long[]> missingRanges(java.nio.file.Path run, JSONObject manifest, Map<String,String> required, long bytes) {
        try {
            if (!LAYOUT.equals(manifest.optString("layout"))) return null;
            JSONArray mods = manifest.getJSONArray("mods");
            Map<String,long[]> all = new HashMap<>();
            for (int i = 0; i < mods.length(); i++) {
                JSONObject mod = mods.getJSONObject(i);
                if (!mod.has("offset")) return null;
                long offset = mod.getLong("offset"), size = mod.getLong("bytes");
                if (offset < 0 || size < 0 || offset > bytes || size > bytes - offset) return null;
                all.put(mod.getString("name"), new long[]{offset, size});
            }
            File dir = run.resolve("mods").toFile();
            Map<String,long[]> wanted = new LinkedHashMap<>();
            long need = 0;
            for (Map.Entry<String,String> e : required.entrySet()) {
                File local = new File(dir, e.getKey());
                if (local.isFile() && !Files.isSymbolicLink(local.toPath()) && e.getValue().equals(PocoHostSync.digest(local))) continue;
                long[] range = all.get(e.getKey());
                if (range == null) return null;
                wanted.put(e.getKey(), range);
                need += range[1];
            }
            // Faltando quase tudo, o pacote inteiro dá a conferência extra do ZIP pelo mesmo custo
            return need * 10 >= bytes * 9 ? null : wanted;
        } catch (Exception e) {
            return null;
        }
    }

    /** Baixa as partes pedidas em paralelo e grava cada uma no seu lugar do arquivo. */
    private static void fetch(AstraTransferDialog d, String code, String member, String generation, int chunk,
                              boolean binary, File file, long bytes, List<Integer> parts) throws Exception {
        long wanted = 0;
        for (int index : parts) wanted += PocoPackRanges.chunkLength(bytes, chunk, index);
        long goal = Math.max(1, wanted);
        AtomicLong got = new AtomicLong();
        d.stage("Baixando do anfitrião", 0, goal);
        try (RandomAccessFile out = new RandomAccessFile(file, "rw")) {
            out.setLength(bytes);
            parallel(parts, index -> {
                int expected = PocoPackRanges.chunkLength(bytes, chunk, index);
                JSONObject body = auth(code, member).put("generation", generation).put("index", index);
                byte[] data;
                if (binary) {
                    data = getBinary(body, expected);
                } else {
                    JSONObject part = request("pack-get", body);
                    data = Base64.decode(part.getString("data"), Base64.DEFAULT);
                }
                if (data.length != expected) throw new IOException("Parte inválida.");
                synchronized (out) {
                    out.seek((long) index * chunk);
                    out.write(data);
                }
                d.progress(got.addAndGet(data.length), goal);
            }, d);
        }
    }

    /** Lê um trecho do arquivo baixado, sem passar do fim do mod. */
    private static final class RangeInput extends InputStream {
        private final RandomAccessFile file;
        private long position;
        private final long end;
        RangeInput(File source, long offset, long length) throws IOException {
            file = new RandomAccessFile(source, "r");
            position = offset;
            end = offset + length;
        }
        @Override public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 255;
        }
        @Override public int read(byte[] b, int off, int len) throws IOException {
            if (position >= end) return -1;
            file.seek(position);
            int n = file.read(b, off, (int) Math.min(len, end - position));
            if (n > 0) position += n;
            return n;
        }
        @Override public void close() throws IOException {
            file.close();
        }
    }

    static boolean uploading() {
        return uploading.get();
    }
    private static void requireInstalledVersion(Profile profile, String id, JSONObject m) throws Exception {
        if (profile == null || id == null || !profile.getRepository().hasVersion(id))
            throw new IOException("Selecione uma instalação existente de Minecraft com o mesmo carregador de mods.");
        String[] installed = installation(profile.getRepository(), id);
        String[] packed = loaderOf(m);
        if (!installed[0].equals(m.getString("minecraft")) || !installed[1].equals(packed[0]) || !installed[2].equals(packed[1]))
            throw new IOException("A versão instalada não é a da sala (Minecraft " + m.getString("minecraft") + " com "
                    + packed[0] + " " + packed[1] + "). Nenhuma versão será baixada ou trocada.");
    }

    /** {versão do Minecraft, carregador de mods, versão do carregador}; carregador vazio quando não há. */
    static String[] installation(FCLGameRepository repo, String id) throws Exception {
        Version resolved = repo.getResolvedPreservingPatchesVersion(id);
        String game = repo.getGameVersion(resolved).orElse("");
        com.tungsten.fclcore.download.LibraryAnalyzer analyzer = com.tungsten.fclcore.download.LibraryAnalyzer.analyze(resolved, game);
        for (com.tungsten.fclcore.download.LibraryAnalyzer.LibraryType type : LOADERS) {
            Optional<String> version = analyzer.getVersion(type);
            if (version.isPresent() && !version.get().isEmpty()) return new String[]{game, type.getPatchId(), version.get()};
        }
        return new String[]{game, "", ""};
    }

    /** Carregador do manifesto; pacotes da 0.45 ou anteriores só têm o campo "forge". */
    static String[] loaderOf(JSONObject m) {
        String loader = m.optString("loader", "");
        if (loader.isEmpty()) return new String[]{"forge", m.optString("forge", "")};
        return new String[]{loader, m.optString("loaderVersion", "")};
    }

    /** Confere o manifesto da sala para qualquer versão do jogo e carregador de mods. */
    static Map<String,String> validate(JSONObject m) throws Exception {
        String[] packed = loaderOf(m);
        if (!m.getString("minecraft").matches("[0-9A-Za-z._+\\- ]{1,40}")
                || !LOADER_IDS.contains(packed[0]) || !packed[1].matches("[0-9A-Za-z._+\\-]{1,64}")
                || !m.getString("sha256").matches("[0-9a-f]{64}")
                || m.getLong("bytes") <= 0 || m.getLong("bytes") > MAX)
            throw new IOException("Manifesto incompatível.");
        JSONArray mods = m.getJSONArray("mods");
        if (mods.length() > MAX_MODS) throw new IOException("Pacote com mods demais.");
        Map<String,String> files = new TreeMap<>();
        for (int i = 0; i < mods.length(); i++) {
            JSONObject item = mods.getJSONObject(i);
            String name = item.getString("name"), hash = item.getString("sha256");
            if (!name.matches("[A-Za-z0-9._ +()\\-]{1,200}") || !name.toLowerCase(Locale.ROOT).endsWith(".jar")
                    || !hash.matches("[0-9a-f]{64}") || item.getLong("bytes") < 0
                    || files.put(name, hash) != null)
                throw new IOException("Lista de mods inválida.");
        }
        return files;
    }

    /** Diferenças entre a instalação local e a sala: versão/carregador e cada JAR (0 = igual). */
    static int compare(Profile profile, String id, JSONObject m, Map<String,String> remote) throws Exception {
        if (profile == null || id == null) return remote.size() + 1;
        FCLGameRepository r = profile.getRepository();
        String[] installed = installation(r, id);
        String[] packed = loaderOf(m);
        int differences = installed[0].equals(m.getString("minecraft")) && installed[1].equals(packed[0]) && installed[2].equals(packed[1]) ? 0 : 1;
        File dir = new File(r.getRunDirectory(id), "mods");
        File[] files = dir.listFiles(f -> f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(".jar") && !AstraOwnMods.own(f.getName()));
        if (dir.exists() && files == null) throw new IOException("Não foi possível ler os mods locais.");
        Map<String,String> local = new HashMap<>();
        if (files != null) for (File f : files) {
            if (Files.isSymbolicLink(f.toPath())) {
                differences++;
                continue;
            }
            local.put(f.getName(), PocoHostSync.digest(f));
        }
        for (Map.Entry<String,String> e : remote.entrySet())
            if (!e.getValue().equals(local.remove(e.getKey()))) differences++;
        return differences + local.size();
    }

    /** Formato rígido do pacote: só manifest.json e os JARs listados, com tamanho e SHA-256 exatos. */
    static void validateArchive(File file, JSONObject expected) throws Exception {
        Map<String,String> required = validate(expected);
        String[] packed = loaderOf(expected);
        Map<String,Long> sizes = new HashMap<>();
        JSONArray list = expected.getJSONArray("mods");
        for (int i = 0; i < list.length(); i++) {
            JSONObject mod = list.getJSONObject(i);
            sizes.put(mod.getString("name"), mod.getLong("bytes"));
        }
        Set<String> names = new HashSet<>(), seen = new HashSet<>();
        long expanded = 0;
        boolean manifestSeen = false;
        try (ZipFile zip = new ZipFile(file)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String path = entry.getName();
                if (!names.add(path) || names.size() > MAX_MODS + 5) throw new IOException("Entradas ZIP inválidas.");
                if (entry.isDirectory()) {
                    if (!path.equals("overrides/") && !path.equals("overrides/mods/")) throw new IOException("Diretório não permitido.");
                    continue;
                }
                long size = entry.getSize();
                if (size < 0 || size > MAX || expanded > MAX - size) throw new IOException("Pacote expandido excede o limite.");
                expanded += size;
                if (path.equals("manifest.json")) {
                    if (size > 262144) throw new IOException("Manifesto ZIP excessivo.");
                    byte[] data;
                    try (InputStream in = zip.getInputStream(entry)) {
                        data = PocoBoundedInput.readAtMost(in, 262145);
                    }
                    if (data.length != size) throw new IOException("Manifesto ZIP inválido.");
                    JSONObject mf = new JSONObject(new String(data, StandardCharsets.UTF_8));
                    JSONObject mc = mf.getJSONObject("minecraft");
                    JSONArray loaders = mc.getJSONArray("modLoaders");
                    if (!"minecraftModpack".equals(mf.optString("manifestType")) || mf.optInt("manifestVersion") != 1
                            || !"overrides".equals(mf.optString("overrides")) || mf.getJSONArray("files").length() != 0
                            || !expected.getString("minecraft").equals(mc.getString("version")) || loaders.length() != 1
                            || !(packed[0] + "-" + packed[1]).equals(loaders.getJSONObject(0).getString("id")))
                        throw new IOException("Versão do ZIP diverge do anfitrião.");
                    manifestSeen = true;
                    continue;
                }
                String prefix = "overrides/mods/";
                if (!path.startsWith(prefix)) throw new IOException("Arquivo não permitido no pacote.");
                String name = path.substring(prefix.length());
                if (!required.containsKey(name) || !seen.add(name) || !Objects.equals(sizes.get(name), size))
                    throw new IOException("Mod inesperado: " + name);
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                long total = 0;
                try (InputStream in = zip.getInputStream(entry)) {
                    byte[] b = new byte[131072];
                    int n;
                    while ((n = in.read(b)) != -1) {
                        total += n;
                        if (total > size) throw new IOException("Mod excede tamanho.");
                        md.update(b, 0, n);
                    }
                }
                if (total != size || !required.get(name).equals(PocoHostSync.sha(md.digest()))) throw new IOException("Mod divergente: " + name);
            }
        }
        if (!manifestSeen || !seen.equals(required.keySet())) throw new IOException("Pacote incompleto.");
    }

    static void download(Activity a, String code, String member, Runnable ready) {
        if (!downloading.compareAndSet(false, true)) {
            toast(a, "Sincronização em andamento.");
            return;
        }
        Profile profile = Profiles.getSelectedProfile();
        String selected = Profiles.getSelectedVersion();
        AstraTransferDialog d = new AstraTransferDialog(a, "Sincronizando mods", null);
        new Thread(() -> {
            File file = null;
            String error = null;
            try {
                d.stage("Consultando a sala");
                JSONObject info = request("pack-info", auth(code, member));
                JSONObject manifest = info.getJSONObject("manifest");
                int chunk = info.getInt("chunk");
                // Serviço novo entrega qualquer pacote em binário; pacote binário exige o serviço novo
                boolean binary = info.optBoolean("binaryGet");
                if (!validChunk(chunk) || (chunk == BIN_CHUNK && !binary) || manifest.getLong("bytes") > MAX)
                    throw new IOException("Pacote incompatível.");
                Map<String,String> required = validate(manifest);
                requireInstalledVersion(profile, selected, manifest);
                long expanded = 0;
                JSONArray mods = manifest.getJSONArray("mods");
                for (int i = 0; i < mods.length(); i++) {
                    long size = mods.getJSONObject(i).getLong("bytes");
                    if (size < 0 || size > MAX - expanded) throw new IOException("Os mods da sala passam de 900 MB.");
                    expanded += size;
                }
                if (compare(profile, selected, manifest, required) != 0) {
                    long bytes = manifest.getLong("bytes");
                    if (a.getCacheDir().getUsableSpace() < bytes + 64L * 1048576)
                        throw new IOException("Espaço insuficiente.");
                    String generation = info.getString("generation");
                    java.nio.file.Path run = profile.getRepository().getRunDirectory(selected).toPath();
                    // Com o pacote novo (mods sem recompressão e com deslocamento), baixa só as partes
                    // dos mods que faltam ou mudaram; senão baixa o pacote inteiro, também em paralelo
                    Map<String,long[]> wanted = missingRanges(run, manifest, required, bytes);
                    file = File.createTempFile("astra-mods-", ".zip", a.getCacheDir());
                    if (wanted != null) {
                        List<long[]> ranges = new ArrayList<>(wanted.values());
                        fetch(d, code, member, generation, chunk, binary, file, bytes, PocoPackRanges.chunksFor(ranges, bytes, chunk));
                    } else {
                        fetch(d, code, member, generation, chunk, binary, file, bytes, PocoPackRanges.all(bytes, chunk));
                        d.stage("Conferindo o pacote");
                        if (!PocoHostSync.digest(file).equals(manifest.getString("sha256")))
                            throw new IOException("SHA-256 divergente.");
                        validateArchive(file, manifest);
                    }
                    JSONObject latest = request("pack-info", auth(code, member));
                    if (!generation.equals(latest.getString("generation"))) throw new IOException("O anfitrião atualizou o pacote.");
                    if (!alive(a) || Profiles.getSelectedProfile() != profile
                            || !Objects.equals(Profiles.getSelectedVersion(), selected)
                            || com.tungsten.fcl.activity.JVMActivity.isGameRunning())
                        throw new IOException("Feche o jogo e mantenha o perfil selecionado para sincronizar.");
                    if (run.toFile().getUsableSpace() < expanded) throw new IOException("Espaço insuficiente na pasta do jogo.");
                    checkCancel(d);
                    d.stage("Instalando os mods");
                    if (wanted != null) {
                        File pack = file;
                        // Cada mod é conferido pelo SHA-256 do manifesto antes de entrar na pasta mods
                        PocoModsOnly.apply(run, name -> {
                            long[] range = wanted.get(name);
                            return range == null ? null : new RangeInput(pack, range[0], range[1]);
                        }, required);
                    } else {
                        try (ZipFile zip = new ZipFile(file)) {
                            PocoModsOnly.apply(run, zip, required);
                        }
                    }
                }
                if (compare(profile, selected, manifest, required) != 0)
                    throw new IOException("A lista final não corresponde aos mods do anfitrião.");
            } catch (Exception e) {
                error = e.getMessage() == null ? "Falha na sincronização." : e.getMessage();
            } finally {
                if (file != null) file.delete();
                downloading.set(false);
            }
            String failure = error;
            a.runOnUiThread(() -> {
                if (!alive(a)) return;
                d.dismiss();
                if (d.cancelled()) {
                    toast(a, "Sincronização cancelada. Nenhum mod foi trocado.");
                    return;
                }
                if (failure != null) {
                    new AlertDialog.Builder(a).setTitle("Sincronização incompleta").setMessage(failure).setPositiveButton("OK", null).show();
                    return;
                }
                if (Profiles.getSelectedProfile() != profile || !Objects.equals(Profiles.getSelectedVersion(), selected)) {
                    toast(a, "Perfil alterado.");
                    return;
                }
                toast(a, "Mods sincronizados. Minecraft e Forge mantidos.");
                ready.run();
            });
        }, "AstraModsOnlyDownload").start();
    }
}
