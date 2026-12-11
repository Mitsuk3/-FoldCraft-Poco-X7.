#include <jni.h>
#include <stdint.h>
#include <math.h>
#include "rnnoise.h"

JNIEXPORT jlong JNICALL Java_com_tungsten_fcl_voice_NeuralNoise_createNative(JNIEnv *env,jobject self) {
    return (jlong)(intptr_t)rnnoise_create();
}
JNIEXPORT jfloat JNICALL Java_com_tungsten_fcl_voice_NeuralNoise_processNative(JNIEnv *env,jobject self,jlong handle,jshortArray pcm) {
    if (!handle || !pcm || (*env)->GetArrayLength(env,pcm)!=960) return -1;
    jshort samples[960]; float in[480],out[480]; float probability=0;
    (*env)->GetShortArrayRegion(env,pcm,0,960,samples);
    if ((*env)->ExceptionCheck(env)) return -1;
    for(int k=0;k<2;k++){
        for(int i=0;i<480;i++) in[i]=samples[k*480+i];
        float p=rnnoise_process_frame((DenoiseState*)(intptr_t)handle,out,in);
        if(p>probability) probability=p;
        for(int i=0;i<480;i++){
            float v=out[i]; if(!isfinite(v)) v=0;
            if(v>32767) v=32767; if(v< -32768) v= -32768;
            samples[k*480+i]=(jshort)v;
        }
    }
    (*env)->SetShortArrayRegion(env,pcm,0,960,samples);
    return probability;
}
JNIEXPORT void JNICALL Java_com_tungsten_fcl_voice_NeuralNoise_destroyNative(JNIEnv *env,jobject self,jlong handle) {
    if(handle) rnnoise_destroy((DenoiseState*)(intptr_t)handle);
}
