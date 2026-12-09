package com.tungsten.fcl.ui.main;
import java.util.Arrays;
import java.util.List;
public final class PocoRuntimePolicyTest {
    private static int checks;
    private static void check(boolean value) {
        checks++;
        if (!value) throw new AssertionError("Check " + checks);
    }
    private static void near(double a, double b) { check(Math.abs(a-b)<1e-9); }
    private static void rejects(List<String> lines) {
        try { PocoRuntimePolicy.threadedTerrain(lines,true); throw new AssertionError("Accepted invalid config"); }
        catch (IllegalArgumentException expected) { checks++; }
    }
    public static void main(String[] args) {
        for (int severe=3;severe<=6;severe++) {
            PocoRuntimePolicy.Thermal t=new PocoRuntimePolicy.Thermal();
            check(!t.update(0,0)); near(t.effectiveScale(.7),.7);
            check(t.update(severe,100)); near(t.effectiveScale(.7),.56); near(t.effectiveScale(.6),.5);
            near(t.effectiveScale(.4),.4); near(t.effectiveScale(1),.8);
            check(!t.update(severe,5000)); check(!t.update(1,10000)); check(!t.update(1,69999));
            check(t.update(0,70000)); near(t.effectiveScale(.7),.7);
            check(t.update(severe,80000)); check(!t.update(1,85000)); check(!t.update(2,140000));
            check(!t.update(0,145000)); check(!t.update(0,204999)); check(t.update(0,205000));
        }
        PocoRuntimePolicy.Thermal paused = new PocoRuntimePolicy.Thermal();
        check(paused.update(3,0));
        check(!paused.update(0,1000));
        paused.pauseObservation();
        check(!paused.update(0,100000));
        check(!paused.update(0,159999));
        check(paused.update(0,160000));
        PocoRuntimePolicy.Thermal unknown = new PocoRuntimePolicy.Thermal();
        check(unknown.update(3,0));
        check(!unknown.update(0,1000));
        check(!unknown.update(-1,60000));
        check(!unknown.update(0,61000));
        check(!unknown.update(0,120999));
        check(unknown.update(0,121000));
        check(PocoRuntimePolicy.forgeHeapMiB(6000, 6500)==4096);
        check(PocoRuntimePolicy.forgeHeapMiB(5000, 4800)==3456);
        check(PocoRuntimePolicy.forgeHeapMiB(3000, 3200)==1920);
        check(PocoRuntimePolicy.forgeHeapMiB(1024, 800)==1024);
        check(PocoRuntimePolicy.forgeHeapMiB(2048, 0)==2048);
        PocoRuntimePolicy.FrameBudget frames=new PocoRuntimePolicy.FrameBudget();
        near(frames.scale(.65),.65);
        frames.observe(20);frames.observe(20);near(frames.scale(.65),.65);
        frames.pause();frames.observe(20);frames.observe(20);frames.observe(20);near(frames.scale(.65),.585);
        for(int i=0;i<3;i++)frames.observe(19);
        near(frames.scale(.65),.52);near(frames.scale(.55),.50);near(frames.scale(.4),.4);
        for(int i=0;i<17;i++)frames.observe(30);
        near(frames.scale(.65),.52);frames.observe(30);near(frames.scale(.65),.585);
        for(int i=0;i<18;i++)frames.observe(30);
        near(frames.scale(.65),.65);
        frames.observe(0);frames.observe(Double.NaN);near(frames.scale(.65),.65);
        PocoRuntimePolicy.FrameBudget critical=new PocoRuntimePolicy.FrameBudget();
        critical.observe(12); near(critical.scale(.65),.65);
        critical.observe(11); near(critical.scale(.65),.455); near(critical.scale(.60),.45);
        critical.observe(19);critical.observe(19);critical.observe(19);near(critical.scale(.65),.455);
        for(int i=0;i<18;i++)critical.observe(30);near(critical.scale(.65),.52);
        List<String> input=Arrays.asList("# config","[client] # section","  alwaysSetupTerrainOffThread = false # keep","other = true","[other]","alwaysSetupTerrainOffThread = false");
        List<String> on=PocoRuntimePolicy.threadedTerrain(input,true);
        check(on.get(2).equals("  alwaysSetupTerrainOffThread = true # keep"));
        check(on.get(5).equals(input.get(5)));
        check(PocoRuntimePolicy.threadedTerrain(on,false).equals(input));
        check(PocoRuntimePolicy.threadedTerrain(on,true).equals(on));
        rejects(Arrays.asList("[other]","alwaysSetupTerrainOffThread = false"));
        rejects(Arrays.asList("[client]","alwaysSetupTerrainOffThread = false","alwaysSetupTerrainOffThread = true"));
        rejects(Arrays.asList("[client]","alwaysSetupTerrainOffThread = 1"));
        System.out.println("Runtime policy passed "+checks+" checks");
    }
}
