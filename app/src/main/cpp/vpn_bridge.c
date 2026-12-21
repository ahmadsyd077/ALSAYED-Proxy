#include <jni.h>
#include "hev-main.h"

// The VPN service owns the descriptor. No configuration file or local proxy port.
JNIEXPORT jint JNICALL
Java_com_alsayed_proxy_PhoneVpnService_runTunnel(JNIEnv *env, jobject self, jbyteArray config, jint fd) {
    jsize n = (*env)->GetArrayLength(env, config);
    if (n <= 0 || n > 4096 || fd < 0) return -1;
    unsigned char buf[4096];
    (*env)->GetByteArrayRegion(env, config, 0, n, (jbyte *)buf);
    if ((*env)->ExceptionCheck(env)) return -1;
    int rc = hev_socks5_tunnel_main_from_str(buf, (unsigned int)n, fd);
    for (volatile unsigned char *p = buf; p < buf + n; ++p) *p = 0;
    return rc;
}

JNIEXPORT void JNICALL
Java_com_alsayed_proxy_PhoneVpnService_stopTunnel(JNIEnv *env, jobject self) {
    hev_socks5_tunnel_quit();
}
