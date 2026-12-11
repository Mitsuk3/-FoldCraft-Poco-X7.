#include <jni.h>
#include <stdint.h>
#include <opus.h>
JNIEXPORT jlong JNICALL Java_com_tungsten_fcl_voice_OpusVoice_createEncoder(JNIEnv *env,jobject self) {
    int err; OpusEncoder *enc=opus_encoder_create(48000,1,OPUS_APPLICATION_VOIP,&err);
    if(err!=OPUS_OK || !enc) return 0;
    opus_encoder_ctl(enc,OPUS_SET_BITRATE(24000));
    opus_encoder_ctl(enc,OPUS_SET_COMPLEXITY(5));
    opus_encoder_ctl(enc,OPUS_SET_SIGNAL(OPUS_SIGNAL_VOICE));
    opus_encoder_ctl(enc,OPUS_SET_DTX(1));
    return (jlong)(intptr_t)enc;
}
JNIEXPORT jlong JNICALL Java_com_tungsten_fcl_voice_OpusVoice_createDecoder(JNIEnv *env,jobject self) {
    int err; OpusDecoder *dec=opus_decoder_create(48000,1,&err);
    return err==OPUS_OK?(jlong)(intptr_t)dec:0;
}
JNIEXPORT jint JNICALL Java_com_tungsten_fcl_voice_OpusVoice_encodeNative(JNIEnv *env,jobject self,jlong handle,jshortArray input,jbyteArray output) {
    if(!handle || !input || !output || (*env)->GetArrayLength(env,input)!=960 || (*env)->GetArrayLength(env,output)<1275) return OPUS_BAD_ARG;
    jshort pcm[960]; unsigned char data[1275];
    (*env)->GetShortArrayRegion(env,input,0,960,pcm);
    if((*env)->ExceptionCheck(env)) return OPUS_BAD_ARG;
    int n=opus_encode((OpusEncoder*)(intptr_t)handle,pcm,960,data,sizeof(data));
    if(n>0) (*env)->SetByteArrayRegion(env,output,0,n,(jbyte*)data);
    return n;
}
JNIEXPORT jint JNICALL Java_com_tungsten_fcl_voice_OpusVoice_decodeNative(JNIEnv *env,jobject self,jlong handle,jbyteArray input,jint size,jshortArray output) {
    if(!handle || !output || (*env)->GetArrayLength(env,output)<960 || size<0 || size>1275 || (size && (!input || (*env)->GetArrayLength(env,input)<size))) return OPUS_BAD_ARG;
    unsigned char data[1275]; jshort pcm[960];
    if(size) (*env)->GetByteArrayRegion(env,input,0,size,(jbyte*)data);
    if((*env)->ExceptionCheck(env)) return OPUS_BAD_ARG;
    int n=opus_decode((OpusDecoder*)(intptr_t)handle,size?data:NULL,size,pcm,960,0);
    if(n>0) (*env)->SetShortArrayRegion(env,output,0,n,pcm);
    return n;
}
JNIEXPORT void JNICALL Java_com_tungsten_fcl_voice_OpusVoice_destroyNative(JNIEnv *env,jobject self,jlong handle,jboolean encoder) {
    if(handle){ if(encoder) opus_encoder_destroy((OpusEncoder*)(intptr_t)handle); else opus_decoder_destroy((OpusDecoder*)(intptr_t)handle); }
}
