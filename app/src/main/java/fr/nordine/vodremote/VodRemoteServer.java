package fr.nordine.vodremote;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.SystemClock;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.io.*;
import java.net.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.util.UUID;
import javax.net.ssl.*;

/** Bound to the current private Wi-Fi interface only. Exists only during an explicitly started TV session. */
public final class VodRemoteServer implements AutoCloseable {
    private final String alias,secret,qr;
    private final KeyStore keys;
    private final SSLServerSocket server;
    private final SessionGate gate;
    private final Wire.Backend backend;
    private volatile Socket current;
    private boolean closed;
    private VodRemoteServer(String alias,KeyStore keys,SSLServerSocket server,Inet4Address host,String pin,Wire.Backend backend){
        this.alias=alias;this.keys=keys;this.server=server;this.backend=backend;
        secret=Wire.randomSecret();
        qr=Wire.VERSION+" "+host.getHostAddress()+" "+server.getLocalPort()+" "+pin+" "+secret;
        gate=new SessionGate(SystemClock::elapsedRealtime,120_000L,45*60_000L);
    }
    public String pairingText(){return qr;}
    public boolean ready(){return gate.ready();}
    public boolean approve(){return gate.approve();}
    public static VodRemoteServer start(Context context,Wire.Backend backend)throws GeneralSecurityException,IOException{
        Inet4Address host=wifi(context);
        String alias="faouzitv-remote-ephemeral-"+UUID.randomUUID();
        KeyStore keys=KeyStore.getInstance("AndroidKeyStore");keys.load(null);
        SSLServerSocket socket=null;
        try{
            KeyPairGenerator gen=KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA,"AndroidKeyStore");
            gen.initialize(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_SIGN|KeyProperties.PURPOSE_VERIFY|KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(2048).setDigests(KeyProperties.DIGEST_SHA256,KeyProperties.DIGEST_SHA384,KeyProperties.DIGEST_SHA512)
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1,KeyProperties.SIGNATURE_PADDING_RSA_PSS)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_PKCS1)
                .build());
            PrivateKey key=gen.generateKeyPair().getPrivate();
            X509Certificate cert=(X509Certificate)keys.getCertificate(alias);
            SSLContext tls=SSLContext.getInstance("TLS");
            final X509KeyManager km=new X509ExtendedKeyManager(){
                public String[] getClientAliases(String t,Principal[] p){return null;}
                public String chooseClientAlias(String[] t,Principal[] p,Socket s){return null;}
                private boolean rsa(String t){return "RSA".equals(t)||"RSASSA-PSS".equals(t);}
                public String[] getServerAliases(String t,Principal[] p){return rsa(t)?new String[]{alias}:null;}
                public String chooseServerAlias(String t,Principal[] p,Socket s){return rsa(t)?alias:null;}
                public String chooseEngineServerAlias(String t,Principal[] p,SSLEngine e){return rsa(t)?alias:null;}
                public X509Certificate[] getCertificateChain(String a){return alias.equals(a)?new X509Certificate[]{cert}:null;}
                public PrivateKey getPrivateKey(String a){return alias.equals(a)?key:null;}
            };
            tls.init(new KeyManager[]{km},null,null);
            socket=(SSLServerSocket)tls.getServerSocketFactory().createServerSocket();
            socket.bind(new InetSocketAddress(host,0),3);
            socket.setSoTimeout(1500);
            socket.setEnabledProtocols(Wire.modern(socket.getSupportedProtocols()));
            VodRemoteServer instance=new VodRemoteServer(alias,keys,socket,host,Wire.pin(cert),backend);
            new Thread(instance::loop,"VodRemote-TLS").start();
            return instance;
        }catch(GeneralSecurityException|IOException|RuntimeException e){
            if(socket!=null)try{socket.close();}catch(IOException ignored){}
            try{keys.deleteEntry(alias);}catch(GeneralSecurityException ignored){}
            throw e;
        }
    }
    private static Inet4Address wifi(Context c)throws IOException{
        ConnectivityManager manager=c.getSystemService(ConnectivityManager.class);
        Network net=manager==null?null:manager.getActiveNetwork();
        if(net==null)throw new IOException("Wi-Fi indisponible");
        NetworkCapabilities caps=manager.getNetworkCapabilities(net);
        LinkProperties links=manager.getLinkProperties(net);
        if(caps==null||!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)||links==null)throw new IOException("Wi-Fi indisponible");
        for(LinkAddress l:links.getLinkAddresses()){
            InetAddress a=l.getAddress();
            if(a instanceof Inet4Address&&a.isSiteLocalAddress())return (Inet4Address)a;
        }
        throw new IOException("Wi-Fi privé IPv4 nécessaire");
    }
    private void loop(){
        long last=0;
        try{
            while(gate.active()&&!server.isClosed()){
                try(SSLSocket s=(SSLSocket)server.accept()){
                    current=s;
                    if(!s.getInetAddress().isSiteLocalAddress())continue;
                    long wait=110-(SystemClock.elapsedRealtime()-last);
                    if(wait>0)try{Thread.sleep(wait);}catch(InterruptedException e){Thread.currentThread().interrupt();break;}
                    last=SystemClock.elapsedRealtime();
                    s.setSoTimeout(Wire.TIMEOUT);
                    s.startHandshake();
                    Wire.one(s.getInputStream(),s.getOutputStream(),s.getInetAddress(),secret,gate,backend);
                }catch(IOException|RuntimeException ignored){
                    // No credentials, catalogue, request content or peer addresses are logged.
                }finally{current=null;}
            }
        }finally{close();}
    }
    @Override public synchronized void close(){
        if(closed)return;closed=true;gate.close();
        try{server.close();}catch(IOException ignored){}
        Socket s=current;if(s!=null)try{s.close();}catch(IOException ignored){}
        try{keys.deleteEntry(alias);}catch(GeneralSecurityException ignored){}
    }
}
