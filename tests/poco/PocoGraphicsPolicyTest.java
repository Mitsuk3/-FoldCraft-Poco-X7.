package com.tungsten.fcl.ui.main;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

public final class PocoGraphicsPolicyTest {
    private static int checks;
    private static void check(boolean value) {
        checks++;
        if (!value) throw new AssertionError("Check " + checks);
    }
    public static void main(String[] args) {
        String[] models={"24095PCADG","24095pcadi","POCO X7","POCO X7 Pro","Other",null};
        for(int i=0;i<models.length;i++){
            check(PocoGraphicsPolicy.isPocoX7(models[i])==(i<3));
            for(String gpu:new String[]{"adreno","mali","any",null}){
                for(boolean current:new boolean[]{false,true}){
                    check(PocoGraphicsPolicy.systemVulkan(current,models[i],gpu)==
                        (current||(i<3&&"adreno".equals(gpu))));
                }
            }
        }
        for(PocoGraphicsPolicy.Preset p:PocoGraphicsPolicy.Preset.values()){
            List<String> input=Arrays.asList("lang:pt_br","key_key.jump:key.keyboard.space","renderDistance:12","maxFps:120","renderDistance:8","resourcePacks:[\"x:y\"]","custom:abc:def","raw line");
            List<String> out=PocoGraphicsPolicy.mergeOptions(input,p);
            for(String line:input) if(!line.startsWith("renderDistance:")&&!line.startsWith("maxFps:"))check(out.contains(line));
            for(Map.Entry<String,String> entry:PocoGraphicsPolicy.options(p).entrySet()){
                check(out.stream().filter(s->s.startsWith(entry.getKey()+":")).count()==1);
                check(out.contains(entry.getKey()+":"+entry.getValue()));
            }
            check(out.contains("renderClouds:false"));
            check(out.contains("enableVsync:false"));
            check(out.equals(PocoGraphicsPolicy.mergeOptions(out,p)));
            check(PocoGraphicsPolicy.mergeOptions(java.util.Collections.emptyList(),p).size()==10);
        }
        check(PocoGraphicsPolicy.Preset.LOADING.chunks==3);
        check(PocoGraphicsPolicy.options(PocoGraphicsPolicy.Preset.LOADING).get("mipmapLevels").equals("0"));
        check(PocoGraphicsPolicy.Preset.JOJO.chunks==3);
        check(PocoGraphicsPolicy.options(PocoGraphicsPolicy.Preset.JOJO).get("particles").equals("2"));
        check(PocoGraphicsPolicy.options(PocoGraphicsPolicy.Preset.JOJO).get("mipmapLevels").equals("0"));
        System.out.println("Passed "+checks+" checks");
    }
}
