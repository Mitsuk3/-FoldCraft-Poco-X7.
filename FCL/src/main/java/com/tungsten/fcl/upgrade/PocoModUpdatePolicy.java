package com.tungsten.fcl.upgrade;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Independent mod channel. No filename-only detection, no downgrade. */
public final class PocoModUpdatePolicy {
    private PocoModUpdatePolicy(){}
    private static final Pattern VERSION=Pattern.compile("([0-9]{1,4})\\.([0-9]{1,4})(?:\\.([0-9]{1,4}))?");
    private static final Pattern ID=Pattern.compile("(?m)^\\s*modId\\s*=\\s*[\"']jojomod[\"']\\s*(?:#.*)?$");
    private static final Pattern V=Pattern.compile("(?m)^\\s*version\\s*=\\s*[\"']([0-9.]+)[\"']\\s*(?:#.*)?$");
    public static boolean validVersion(String s){
        return s!=null&&VERSION.matcher(s).matches();}
    public static int compare(String a,String b){
        if(!validVersion(a)||!validVersion(b))throw new IllegalArgumentException("Versão inválida");
        String[] x=a.split("\\."),y=b.split("\\.");
        for(int i=0;i<3;i++){
            int n=i<x.length?Integer.parseInt(x[i]):0,m=i<y.length?Integer.parseInt(y[i]):0;
            if(n!=m)return Integer.compare(n,m);}
        return 0;
    }
    /** The section must describe the mod itself, not a dependency. */
    public static String versionFromToml(String toml){
        if(toml==null)return null;
        String[] lines=toml.split("\\r?\\n");StringBuilder section=new StringBuilder();boolean mod=false;
        for(String line:lines){
            String t=line.trim();
            if(t.startsWith("[")){
                if(mod){
                    String found=versionFromSection(section.toString());if(found!=null)return found;}
                mod=t.equals("[[mods]]")||t.startsWith("[[mods]] #");
                section.setLength(0);
            }else if(mod)section.append(line).append('\n');
        }
        return mod?versionFromSection(section.toString()):null;
    }
    private static String versionFromSection(String section){
        if(!ID.matcher(section).find())return null;
        Matcher m=V.matcher(section);
        return m.find()&&validVersion(m.group(1))?m.group(1):null;
    }
    public static boolean acceptedAsset(String version,String name){
        return validVersion(version)&&name!=null&&name.matches("JoJoBizarreSurvival_1\\.15\\.2_V"+
                Pattern.quote(version)+"(?:_[A-Za-z0-9_-]{1,150})?\\.jar");
    }
    public static boolean validDigest(String digest){
        return digest!=null&&digest.matches("sha256:[0-9a-fA-F]{64}");}
}
