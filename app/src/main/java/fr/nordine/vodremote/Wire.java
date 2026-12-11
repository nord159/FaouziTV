package fr.nordine.vodremote;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.*;
import java.util.*;
import javax.net.ssl.*;

public final class Wire {
    public static final int TIMEOUT=3500, MAX=30, PORT_MIN=1024, SECRET_N=32;
    public static final String VERSION="VODTV1";
    public static final String TABS="|HOME|MOVIES|SERIES|KIDS|MANGA|GAMES|MYLIST|LIVE|MARVEL|DRAGON|ONEPIECE|";
    public static final String KEYS="|UP|DOWN|LEFT|RIGHT|OK|BACK|";
    public static final String APPS="|NETFLIX|SMARTTUBE|";
    private Wire(){}
    static boolean has(String table,String value){return value.matches("[A-Z]+")&&table.contains("|"+value+"|");}
    public static boolean validType(String value){return "MOVIES".equals(value)||"SERIES".equals(value);}
    public static final class Pair {
        public final Inet4Address host;
        public final int port;
        public final String pin, secret;
        private Pair(Inet4Address h,int p,String f,String s){host=h;port=p;pin=f;secret=s;}
        public static Pair parse(String input)throws IOException{
            if(input==null||input.length()>180)throw new IOException("Format invalide");
            String[] p=input.trim().split(" ");
            if(p.length!=5||!VERSION.equals(p[0])||!p[2].matches("[0-9]{4,5}")||
                !p[3].matches("[0-9a-f]{64}")||!p[4].matches("[0-9a-f]{32}"))throw new IOException("Format invalide");
            String[] quads=p[1].split("\\.",-1);
            if(quads.length!=4)throw new IOException("Adresse invalide");
            int port=Integer.parseInt(p[2]);if(port<PORT_MIN||port>65535)throw new IOException("Port invalide");
            byte[] ip=new byte[4];
            for(int i=0;i<4;i++){if(!quads[i].matches("0|[1-9][0-9]{0,2}"))throw new IOException("Adresse invalide");int n=Integer.parseInt(quads[i]);if(n>255)throw new IOException("Adresse invalide");ip[i]=(byte)n;}
            Inet4Address addr=(Inet4Address)InetAddress.getByAddress(ip);
            if(!addr.isSiteLocalAddress())throw new IOException("Adresse hors réseau privé");
            return new Pair(addr,port,p[3],p[4]);
        }
        @Override public String toString(){return VERSION+" "+host.getHostAddress()+" "+port+" "+pin+" "+secret;}
    }
    public static String hex(byte[] b){StringBuilder s=new StringBuilder();for(byte x:b){s.append("0123456789abcdef".charAt((x>>>4)&15));s.append("0123456789abcdef".charAt(x&15));}return s.toString();}
    public static String pin(X509Certificate leaf)throws GeneralSecurityException{return hex(MessageDigest.getInstance("SHA-256").digest(leaf.getEncoded()));}
    public static String randomSecret(){byte[] b=new byte[16];new SecureRandom().nextBytes(b);return hex(b);}
    static boolean same(String a,String b){return MessageDigest.isEqual(a.getBytes(StandardCharsets.US_ASCII),b.getBytes(StandardCharsets.US_ASCII));}
    public static SSLContext pinned(String expected)throws GeneralSecurityException{
        final X509TrustManager trust=new X509TrustManager(){
            public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}
            public void checkClientTrusted(X509Certificate[] c,String a)throws CertificateException{throw new CertificateException("Client certificate not accepted");}
            public void checkServerTrusted(X509Certificate[] c,String a)throws CertificateException{
                if(c==null||c.length!=1)throw new CertificateException("Unexpected certificate chain");
                try{
                    c[0].checkValidity();
                    if(!same(expected,pin(c[0])))throw new CertificateException("Pin mismatch");
                }catch(GeneralSecurityException e){throw new CertificateException("Untrusted device",e);}
            }
        };
        SSLContext ssl=SSLContext.getInstance("TLS");ssl.init(null,new TrustManager[]{trust},null);return ssl;
    }
    public static String[] modern(String[] protocols){
        ArrayList<String> r=new ArrayList<>();for(String p:protocols)if("TLSv1.2".equals(p)||"TLSv1.3".equals(p))r.add(p);
        if(r.isEmpty())throw new IllegalStateException("TLS incompatible");return r.toArray(new String[0]);
    }

    static void put(DataOutputStream d,String s)throws IOException{
        byte[] b=s.getBytes(StandardCharsets.UTF_8);if(b.length>512)throw new IOException("Field exceeds limit");
        d.writeShort(b.length);d.write(b);
    }
    static String take(DataInputStream d,int max)throws IOException{
        int len=d.readUnsignedShort();if(len>max)throw new IOException("Field exceeds limit");
        byte[] bytes=new byte[len];d.readFully(bytes);return new String(bytes,StandardCharsets.UTF_8);
    }

    public static final class Title {
        public final String type, label; public final int id, year;
        public Title(String type,int id,String label,int year){
            this.type=type;this.id=id;this.year=year>=1900&&year<=2200?year:0;
            String s=label==null?"":label.replaceAll("[\\p{Cc}\\p{Cf}]"," ").trim();
            // The input is a catalogue title, not a synopsis or a source URL.
            this.label=s.length()>160?s.substring(0,160):s;
        }
        public boolean safe(){
            String lower=label.toLowerCase(Locale.ROOT);
            return validType(type)&&id>0&&!label.isEmpty()&&!lower.contains("://")&&!lower.contains("password=")
                &&!lower.contains("username=")&&!lower.contains("token=")&&!lower.contains("user=");
        }
    }

    public interface Backend {
        List<Title> query(String type,String search);
        boolean open(String type,int id);
        boolean tab(String name);
        boolean app(String name);
        boolean key(String name);
    }

    public interface Gate {
        boolean authorize(InetAddress address); // sets a single candidate; TV approval required separately.
    }
    public static void one(InputStream input,OutputStream output,InetAddress peer,String secret,Gate gate,Backend backend)throws IOException{
        DataInputStream in=new DataInputStream(input);
        DataOutputStream d=new DataOutputStream(output);
        if(!same(secret,take(in,SECRET_N))){put(d,"DENIED");d.flush();return;}
        String op=take(in,12), a=take(in,24), b=take(in,120);
        if(!gate.authorize(peer)){put(d,"WAIT");d.flush();return;}
        switch(op){
            case "HELLO":put(d,"OK");break;
            case "QUERY":
                if(!validType(a)){put(d,"INVALID");break;}
                List<Title> results=new ArrayList<>();
                for(Title t:backend.query(a,b))if(t.safe()&&a.equals(t.type)){results.add(t);if(results.size()==MAX)break;}
                put(d,"RESULT");d.writeByte(results.size());
                for(Title t:results){d.writeInt(t.id);d.writeShort(t.year);put(d,t.label);}
                break;
            case "OPEN":
                int id=-1;if(b.matches("[1-9][0-9]{0,9}"))try{id=Integer.parseInt(b);}catch(NumberFormatException ignored){}
                put(d,validType(a)&&id>0&&backend.open(a,id)?"OK":"UNAVAILABLE");break;
            case "TAB":put(d,has(TABS,a)&&backend.tab(a)?"OK":"UNAVAILABLE");break;
            case "APP":put(d,has(APPS,a)&&backend.app(a)?"OK":"UNAVAILABLE");break;
            case "KEY":put(d,has(KEYS,a)&&backend.key(a)?"OK":"UNAVAILABLE");break;
            default:put(d,"INVALID");
        }
        d.flush();
    }
    public static final class Reply {
        public final String status; public final List<Title> items;
        Reply(String s,List<Title> i){status=s;items=Collections.unmodifiableList(i);}
    }
    public static Reply request(Pair p,SSLContext c,String op,String a,String b)throws IOException{
        try(SSLSocket s=(SSLSocket)c.getSocketFactory().createSocket()){
            s.setEnabledProtocols(modern(s.getSupportedProtocols()));s.setSoTimeout(TIMEOUT);
            s.connect(new InetSocketAddress(p.host,p.port),TIMEOUT);
            s.startHandshake();
            DataOutputStream out=new DataOutputStream(s.getOutputStream());
            put(out,p.secret);put(out,op);put(out,a);put(out,b);out.flush();
            DataInputStream in=new DataInputStream(s.getInputStream());
            String result=take(in,16);
            List<Title> titles=new ArrayList<>();
            if("RESULT".equals(result)){
                int n=in.readUnsignedByte();if(n>MAX)throw new IOException("Too many results");
                for(int i=0;i<n;i++){
                    int id=in.readInt(), y=in.readUnsignedShort();
                    Title t=new Title(a,id,take(in,512),y);
                    if(!t.safe())throw new IOException("Invalid title");
                    titles.add(t);
                }
            }
            return new Reply(result,titles);
        }
    }
}
