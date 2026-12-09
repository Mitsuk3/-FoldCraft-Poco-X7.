package com.tungsten.fcl.upgrade;
public final class PocoModUpdatePolicyTest{
    private static int count;
    private static void ok(boolean v){if(!v)throw new AssertionError("test "+count);count++;}
    public static void main(String[] args){
        ok(PocoModUpdatePolicy.compare("17.08","17.07")>0);
        ok(PocoModUpdatePolicy.compare("17.10","17.9")>0);
        ok(PocoModUpdatePolicy.compare("18.0","17.99")>0);
        ok(PocoModUpdatePolicy.compare("17.08","17.8")==0);
        ok(PocoModUpdatePolicy.compare("17.08","17.08.1")<0);
        ok(!PocoModUpdatePolicy.validVersion("17.08-beta"));
        ok(!PocoModUpdatePolicy.validVersion("17"));
        ok("17.08".equals(PocoModUpdatePolicy.versionFromToml("[[mods]]\nmodId=\"jojomod\"\nversion=\"17.08\"\n[[dependencies.jojomod]]\nmodId=\"forge\"")));
        ok(PocoModUpdatePolicy.versionFromToml("[[mods]]\nmodId=\"other\"\nversion=\"17.08\"\n[[dependencies.other]]\nmodId=\"jojomod\"\nversion=\"17.08\"")==null);
        ok(PocoModUpdatePolicy.acceptedAsset("17.08","JoJoBizarreSurvival_1.15.2_V17.08_IA_Missoes_Agarrar.jar"));
        ok(!PocoModUpdatePolicy.acceptedAsset("17.08","JoJoBizarreSurvival_1.15.2_V17.07.jar"));
        ok(!PocoModUpdatePolicy.acceptedAsset("17.08","../JoJoBizarreSurvival_1.15.2_V17.08.jar"));
        ok(!PocoModUpdatePolicy.acceptedAsset("17.08","JoJoBizarreSurvival_1.15.2_V17.08.apk"));
        ok(PocoModUpdatePolicy.validDigest("sha256:"+"a".repeat(64)));
        ok(!PocoModUpdatePolicy.validDigest("sha256:bad"));
        System.out.println(count+" mod update policy checks passed");
    }
}
