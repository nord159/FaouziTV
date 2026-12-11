package fr.nordine.vodremote;

import java.net.*;
import java.util.function.LongSupplier;

/** One authenticated candidate, explicitly confirmed on TV, monotonic expiry, revocable. */
public final class SessionGate implements Wire.Gate {
    private final LongSupplier now;
    private final long pairUntil, expires;
    private InetAddress candidate;
    private boolean approved, closed;
    public SessionGate(LongSupplier now,long pairMs,long lifeMs){
        this.now=now;long start=now.getAsLong();pairUntil=start+pairMs;expires=start+lifeMs;
    }
    private boolean live(){return !closed&&now.getAsLong()<expires;}
    public synchronized boolean authorize(InetAddress peer){
        if(!live()||!peer.isSiteLocalAddress())return false;
        if(!approved&&now.getAsLong()<pairUntil&&candidate==null)candidate=peer;
        return approved&&peer.equals(candidate);
    }
    public synchronized boolean ready(){
        return live()&&!approved&&candidate!=null&&now.getAsLong()<pairUntil;
    }
    public synchronized boolean approve(){
        if(!ready())return false;
        approved=true;return true;
    }
    public synchronized boolean active(){return live()&&(approved||now.getAsLong()<pairUntil);}
    public synchronized void close(){closed=true;candidate=null;approved=false;}
}
