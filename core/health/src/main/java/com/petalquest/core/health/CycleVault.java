package com.petalquest.core.health;

import android.content.Context;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Device-local authenticated vault. All operations share this instance's monitor.
 * Keep one instance per application; never persist snapshots or export without explicit consent. */
public final class CycleVault {
    private static CycleVault applicationInstance;
    public static synchronized CycleVault getInstance(Context context) {
        if (applicationInstance == null) applicationInstance = new CycleVault(context.getApplicationContext());
        return applicationInstance;
    }
    private static final String ALIAS = "petalquest.privatecycle.wrap.v1";
    private static final byte[] HEADER = new byte[]{80,81,67,86,1};
    private final AtomicFile vault, wrapped;
    private byte[] dataKey;
    private Snapshot state;
    private long generation;

    public static final class VaultException extends Exception {
        public VaultException(String message, Throwable cause) { super(message, cause); }
    }
    public static final class Period {
        public final String id, startDate, endDate, pausedThrough;
        public final long reviewedVersion;
        public Period(String id, String startDate, String endDate) {
            this(id,startDate,endDate,null,-1);
        }
        private Period(String id,String startDate,String endDate,String pausedThrough,long reviewedVersion) {
            this.id=id; this.startDate=startDate; this.endDate=endDate;
            this.pausedThrough=pausedThrough; this.reviewedVersion=Math.max(0L,reviewedVersion);
        }
        public String visibleThrough(String today) {
            return endDate!=null ? endDate : pausedThrough!=null ? pausedThrough : today;
        }
        // Preserve the earliest unreviewed pause, even across multiple lock cycles.
        public Period onPhoneAccess(String lockedOn,long version) {
            if(endDate!=null || pausedThrough!=null || lockedOn==null || reviewedVersion>=version || startDate.compareTo(lockedOn)>0) return this;
            return new Period(id,startDate,null,lockedOn,reviewedVersion);
        }
        public Period afterPhoneLocks(SortedMap<Long,String> locks,boolean locked) {
            if(endDate!=null || pausedThrough!=null) return this;
            for(Map.Entry<Long,String> lock:locks.entrySet()) {
                Period next=onPhoneAccess(lock.getValue(),lock.getKey());
                if(next!=this) return next;
            }
            // An offline period may have started during the current lock.
            return locked && !locks.isEmpty() ? onPhoneAccess(startDate,locks.lastKey()) : this;
        }
        public Period reviewed(long version) {
            return new Period(id,startDate,endDate,null,version);
        }
        public int inclusiveLength() { return endDate == null ? 0 : days(startDate,endDate)+1; }
    }
    public static final class Observation {
        public final String date, flow, consistency, painLocation, notes;
        public final Integer pain; public final boolean restored;
        public final List<String> symptoms;
        public Observation(String date,String flow,String consistency,Integer pain,String painLocation,List<String> symptoms,String notes) {
            this(date,flow,consistency,pain,painLocation,symptoms,notes,false);
        }
        public Observation(String date,String flow,String consistency,Integer pain,String painLocation,List<String> symptoms,String notes,boolean restored) {
            this.restored=restored; this.date=date; this.flow=flow; this.consistency=consistency; this.pain=pain;
            this.painLocation=painLocation; this.notes=notes;
            this.symptoms=Collections.unmodifiableList(new ArrayList<>(symptoms == null ? Collections.emptyList() : symptoms));
        }
    }
    public static final class Snapshot {
        public final List<Period> periods;
        public final List<Observation> observations;
        private Snapshot(List<Period> p,List<Observation> o) {
            periods=Collections.unmodifiableList(new ArrayList<>(p)); observations=Collections.unmodifiableList(new ArrayList<>(o));
        }
    }
    public CycleVault(Context context) {
        File dir=new File(context.getApplicationContext().getNoBackupFilesDir(),"private_cycle");
        vault=new AtomicFile(new File(dir,"vault.enc")); wrapped=new AtomicFile(new File(dir,"key.enc"));
    }
    private KeyStore store() throws Exception { KeyStore s=KeyStore.getInstance("AndroidKeyStore"); s.load(null); return s; }
    private boolean exists(AtomicFile f) { return f.getBaseFile().exists() || new File(f.getBaseFile()+".bak").exists(); }
    /** Creates only the authentication-bound wrapping key. Call before opening the OS prompt. */
    public synchronized void prepareKey() throws VaultException {
        try {
            KeyStore s=store();
            if (s.containsAlias(ALIAS)) return;
            if(exists(vault)||exists(wrapped)) throw new IOException("Missing existing wrapping key");
            KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
            KeyGenParameterSpec.Builder b=new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setUserAuthenticationRequired(true);
            if(Build.VERSION.SDK_INT>=30) b.setUserAuthenticationParameters(30,KeyProperties.AUTH_BIOMETRIC_STRONG|KeyProperties.AUTH_DEVICE_CREDENTIAL);
            else b.setUserAuthenticationValidityDurationSeconds(30);
            g.init(b.build()); g.generateKey();
        } catch(Exception e) { throw failure(e); }
    }
    /** Must be called only following successful OS authentication, including for an empty vault. */
    public synchronized long unlockAfterAuthentication() throws VaultException {
        lock();
        byte[] candidate=null;
        try {
            SecretKey wrapping=(SecretKey)store().getKey(ALIAS,null);
            if(wrapping==null) throw new IOException("Key unavailable");
            Snapshot loaded;
            if(exists(wrapped)) {
                candidate=decrypt(wrapping,wrapped.readFully());
                if(candidate.length!=32 || !exists(vault)) throw new IOException("Incomplete vault");
                byte[] plain=decrypt(new SecretKeySpec(candidate,"AES"),vault.readFully());
                try { loaded=decode(new String(plain,StandardCharsets.UTF_8)); } finally { Arrays.fill(plain,(byte)0); }
            } else {
                if(exists(vault)) throw new IOException("Missing data key");
                candidate=new byte[32]; new SecureRandom().nextBytes(candidate);
                // Wrapping is itself authentication-bound, so no plaintext is made available before auth.
                write(wrapped,encrypt(wrapping,candidate));
                loaded=new Snapshot(Collections.emptyList(),Collections.emptyList());
                persist(candidate,loaded);
            }
            dataKey=candidate; candidate=null; state=loaded; return generation;
        } catch(Exception e) { throw failure(e); }
        finally { if(candidate!=null) Arrays.fill(candidate,(byte)0); }
    }
    public synchronized void lock() { if(dataKey!=null) Arrays.fill(dataKey,(byte)0); dataKey=null; state=null; generation++; }
    public synchronized boolean isUnlocked() { return dataKey!=null; }
    public synchronized long generation() { return generation; }
    public synchronized Snapshot snapshot() { require(generation); return new Snapshot(state.periods,state.observations); }
    private void require(long token) { if(dataKey==null||token!=generation) throw new IllegalStateException("Unlock the private cycle journal again."); }
    public synchronized void pauseForPhoneLock(long token,boolean locked,SortedMap<Long,String> locks) throws VaultException {
        require(token);
        List<Period> list=new ArrayList<>(state.periods);
        for(int i=0;i<list.size();i++) {
            Period p=list.get(i);
            Period next=p.afterPhoneLocks(locks,locked);
            if(next!=p) {
                list.set(i,next);
                commit(new Snapshot(list,state.observations));
                return; // Non-overlap validation permits at most one open period.
            }
        }
    }
    public synchronized void savePeriod(long token,Period p) throws VaultException {
        require(token); List<Period> list=new ArrayList<>(state.periods); list.removeIf(x->x.id.equals(p.id)); list.add(p);
        commit(new Snapshot(list,state.observations));
    }
    public synchronized void deletePeriod(long token,String id) throws VaultException {
        require(token); List<Period> list=new ArrayList<>(state.periods); list.removeIf(x->x.id.equals(id)); commit(new Snapshot(list,state.observations));
    }
    public synchronized void saveObservation(long token,Observation o) throws VaultException {
        require(token); List<Observation> list=new ArrayList<>(state.observations); list.removeIf(x->x.date.equals(o.date)); list.add(o); commit(new Snapshot(state.periods,list));
    }
    public synchronized void deleteObservation(long token,String date) throws VaultException {
        require(token); List<Observation> list=new ArrayList<>(state.observations); list.removeIf(x->x.date.equals(date)); commit(new Snapshot(state.periods,list));
    }
    public String exportEncrypted(long token,char[] passphrase) throws VaultException {
        byte[] plain=null,key=null; PBEKeySpec spec=null;
        try {
            synchronized(this) { require(token); }
            if(passphrase==null||passphrase.length<12||passphrase.length>1024) throw new IllegalArgumentException("Use 12 to 1024 characters for the backup password.");
            byte[] salt=new byte[16]; new SecureRandom().nextBytes(salt);
            String kdf=Build.VERSION.SDK_INT>=26?"PBKDF2WithHmacSHA256":"PBKDF2WithHmacSHA1";
            int iterations=Build.VERSION.SDK_INT>=26?600000:1000000;
            spec=new PBEKeySpec(passphrase,salt,iterations,256);
            key=SecretKeyFactory.getInstance(kdf).generateSecret(spec).getEncoded();
            JSONObject metadata=new JSONObject().put("format","petalquest-cycle-backup").put("version",1).put("kdf",kdf).put("iterations",iterations).put("salt",android.util.Base64.encodeToString(salt,android.util.Base64.NO_WRAP));
            // The exact UTF-8 metadata string is authenticated; do not reserialize it for restore.
            String aad=metadata.toString(); Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(key,"AES")); c.updateAAD(aad.getBytes(StandardCharsets.UTF_8));
            synchronized(this) {
                require(token);
                if(state.periods.size()>2000||state.observations.size()>10000) throw new IOException("Backup entry limit exceeded");
                plain=encode(state).toString().getBytes(StandardCharsets.UTF_8);
                String envelope=new JSONObject().put("metadata",aad).put("iv",android.util.Base64.encodeToString(c.getIV(),android.util.Base64.NO_WRAP)).put("ciphertext",android.util.Base64.encodeToString(c.doFinal(plain),android.util.Base64.NO_WRAP)).toString();
                if(envelope.getBytes(StandardCharsets.UTF_8).length>4*1024*1024) throw new IOException("Backup byte limit exceeded");
                return envelope;
            }
        } catch(IllegalArgumentException|IllegalStateException e) { throw e; }
        catch(Exception e) { throw new VaultException("The encrypted backup could not be created.",e); }
        finally { if(passphrase!=null) Arrays.fill(passphrase,'\0'); if(spec!=null) spec.clearPassword(); if(key!=null) Arrays.fill(key,(byte)0); if(plain!=null) Arrays.fill(plain,(byte)0); }
    }
    /** Read/decrypt only. Caller must obtain phone authentication and separately confirm merge. */
    public Snapshot readBackup(long token,String envelope,char[] passphrase) throws VaultException {
        byte[] key=null,plain=null; PBEKeySpec spec=null;
        try {
            synchronized(this) { require(token); }
            if(envelope==null||envelope.length()>4*1024*1024||passphrase==null||passphrase.length<12||passphrase.length>1024) throw new IOException("Invalid backup bounds");
            JSONObject root=new JSONObject(envelope);String aad=string(root,"metadata");
            if(aad.length()>2048) throw new IOException("Invalid metadata");
            JSONObject metadata=new JSONObject(aad);String kdf=string(metadata,"kdf");int iterations=integer(metadata,"iterations");
            if(!"petalquest-cycle-backup".equals(string(metadata,"format"))||integer(metadata,"version")!=1) throw new IOException("Unsupported backup");
            if(!(("PBKDF2WithHmacSHA256".equals(kdf)&&iterations==600000)||("PBKDF2WithHmacSHA1".equals(kdf)&&iterations==1000000))) throw new IOException("Unsupported derivation");
            byte[] salt=android.util.Base64.decode(string(metadata,"salt"),android.util.Base64.NO_WRAP);
            byte[] iv=android.util.Base64.decode(string(root,"iv"),android.util.Base64.NO_WRAP);
            byte[] ciphertext=android.util.Base64.decode(string(root,"ciphertext"),android.util.Base64.NO_WRAP);
            if(salt.length!=16||iv.length!=12||ciphertext.length<16) throw new IOException("Invalid envelope");
            spec=new PBEKeySpec(passphrase,salt,iterations,256);key=SecretKeyFactory.getInstance(kdf).generateSecret(spec).getEncoded();
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,iv));cipher.updateAAD(aad.getBytes(StandardCharsets.UTF_8));
            plain=cipher.doFinal(ciphertext);String decoded=new String(plain,StandardCharsets.UTF_8);
            JSONObject bounded=new JSONObject(decoded);
            if(bounded.getJSONArray("periods").length()>2000||bounded.getJSONArray("observations").length()>10000) throw new IOException("Backup too large");
            Snapshot incoming=decode(decoded);
            synchronized(this) { require(token); }
            return incoming;
        } catch(Exception e) { throw new VaultException("Backup could not be opened. Check the passphrase and supported backup file. No journal entries changed.",e); }
        finally { if(passphrase!=null) Arrays.fill(passphrase,'\0');if(spec!=null) spec.clearPassword();if(key!=null) Arrays.fill(key,(byte)0);if(plain!=null) Arrays.fill(plain,(byte)0); }
    }
    public static final class MergePlan {
        private final Snapshot baseline,incoming;
        public final List<String> conflicts;
        private MergePlan(Snapshot b,Snapshot i,List<String> c) {baseline=b;incoming=i;conflicts=Collections.unmodifiableList(c);}
        public int periodCount(){return incoming.periods.size();}
        public int observationCount(){return incoming.observations.size();}
    }
    private static boolean overlaps(Period a,Period b){return a.startDate.compareTo(b.endDate==null?today():b.endDate)<=0&&b.startDate.compareTo(a.endDate==null?today():a.endDate)<=0;}
    private static boolean same(Period a,Period b){return a.id.equals(b.id)&&a.startDate.equals(b.startDate)&&Objects.equals(a.endDate,b.endDate);}
    private static boolean same(Observation a,Observation b){return Objects.equals(a.flow,b.flow)&&Objects.equals(a.consistency,b.consistency)&&Objects.equals(a.pain,b.pain)&&Objects.equals(a.painLocation,b.painLocation)&&a.symptoms.equals(b.symptoms)&&Objects.equals(a.notes,b.notes);}
    private static String details(Observation o){return o.date+" | "+Objects.toString(o.flow,"")+" | "+Objects.toString(o.consistency,"")+" | Pain "+Objects.toString(o.pain,"")+" | "+Objects.toString(o.painLocation,"")+" | "+o.symptoms+" | "+Objects.toString(o.notes,"");}
    public synchronized MergePlan previewMerge(long token,Snapshot incoming){
        require(token);validate(incoming);List<String> c=new ArrayList<>();
        for(Period p:incoming.periods){List<Period> found=new ArrayList<>();for(Period x:state.periods)if(x.id.equals(p.id)||overlaps(x,p))found.add(x);if(!found.isEmpty()&&!(found.size()==1&&same(found.get(0),p)))c.add("period:"+p.id);}
        for(Observation o:incoming.observations)for(Observation x:state.observations)if(x.date.equals(o.date)&&!same(x,o))c.add("entry:"+o.date);
        return new MergePlan(state,incoming,c);
    }
    public synchronized List<String> describeConflict(long token,MergePlan plan,String key){
        require(token);if(state!=plan.baseline)throw new IllegalStateException("Journal changed; reopen backup.");List<String> text=new ArrayList<>();
        for(Period p:plan.incoming.periods)if(key.equals("period:"+p.id)){text.add("Backup period: "+p.startDate+" to "+Objects.toString(p.endDate,"ongoing"));for(Period x:state.periods)if(x.id.equals(p.id)||overlaps(x,p))text.add("Local period replaced if backup chosen: "+x.startDate+" to "+Objects.toString(x.endDate,"ongoing"));}
        for(Observation o:state.observations)if(key.equals("entry:"+o.date))text.add("Local: "+details(o));
        for(Observation o:plan.incoming.observations)if(key.equals("entry:"+o.date))text.add("Backup: "+details(o));return text;
    }
    public synchronized boolean mergeChoicesConsistent(long token,MergePlan plan,Map<String,Boolean> choices){
        require(token);if(state!=plan.baseline)return false;
        for(Period local:state.periods){boolean keep=false,replace=false;
            for(Period incoming:plan.incoming.periods)if(local.id.equals(incoming.id)||overlaps(local,incoming)){
                Boolean choice=choices.get("period:"+incoming.id);
                if(Boolean.TRUE.equals(choice))replace=true;if(Boolean.FALSE.equals(choice))keep=true;
            }
            if(keep&&replace)return false;
        }return true;
    }
    public synchronized void applyMerge(long token,MergePlan plan,Map<String,Boolean> choices)throws VaultException{
        require(token);if(state!=plan.baseline)throw new IllegalStateException("Journal changed; reopen backup.");
        if(!choices.keySet().equals(new HashSet<>(plan.conflicts))||choices.containsValue(null))throw new IllegalArgumentException("Resolve every conflict.");
        if(!mergeChoicesConsistent(token,plan,choices))throw new IllegalArgumentException("Overlapping period choices disagree. Review all linked periods.");
        List<Period> ps=new ArrayList<>(state.periods);List<Observation> os=new ArrayList<>(state.observations);
        for(Period p:plan.incoming.periods){
            if(plan.conflicts.contains("period:"+p.id)&&!choices.get("period:"+p.id))continue;
            // A duplicate from an older backup must not clear a local pause or review.
            if(ps.stream().anyMatch(x->same(x,p)))continue;
            ps.removeIf(x->x.id.equals(p.id)||overlaps(x,p));ps.add(p);
        }
        for(Observation o:plan.incoming.observations){boolean identical=false;for(Observation x:os)if(x.date.equals(o.date)&&same(x,o))identical=true;if(identical)continue;if(plan.conflicts.contains("entry:"+o.date)&&!choices.get("entry:"+o.date))continue;os.removeIf(x->x.date.equals(o.date));os.add(new Observation(o.date,o.flow,o.consistency,o.pain,o.painLocation,o.symptoms,o.notes,true));}
        commit(new Snapshot(ps,os));
    }
    /** UI must obtain explicit destructive confirmation first. Does not touch any family data. */
    public synchronized void resetConfirmed() throws VaultException {
        lock(); try { vault.delete(); wrapped.delete(); store().deleteEntry(ALIAS);
            if(exists(vault)||exists(wrapped)) throw new IOException("Deletion incomplete");
        } catch(Exception e) { throw failure(e); }
    }
    private void commit(Snapshot next) throws VaultException {
        validate(next); try { persist(dataKey,next); state=next; } catch(Exception e) { lock(); throw failure(e); }
    }
    private void persist(byte[] key,Snapshot s) throws Exception {
        byte[] plain=encode(s).toString().getBytes(StandardCharsets.UTF_8);
        try { write(vault,encrypt(new SecretKeySpec(key,"AES"),plain)); } finally { Arrays.fill(plain,(byte)0); }
    }
    private static byte[] encrypt(SecretKey key,byte[] plain) throws Exception {
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE,key); c.updateAAD(HEADER);
        byte[] iv=c.getIV(), body=c.doFinal(plain);
        ByteArrayOutputStream out=new ByteArrayOutputStream(); out.write(HEADER); out.write(iv.length); out.write(iv); out.write(body); return out.toByteArray();
    }
    private static byte[] decrypt(SecretKey key,byte[] value) throws Exception {
        if(value.length<HEADER.length+1+12+16 || !Arrays.equals(HEADER,Arrays.copyOf(value,HEADER.length)) || value[HEADER.length]!=12) throw new IOException("Invalid vault envelope");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,value,HEADER.length+1,12)); c.updateAAD(HEADER);
        return c.doFinal(value,HEADER.length+13,value.length-HEADER.length-13);
    }
    private static void write(AtomicFile file,byte[] bytes) throws IOException {
        File dir=file.getBaseFile().getParentFile(); if(!dir.isDirectory()&&!dir.mkdirs()) throw new IOException("Storage unavailable");
        FileOutputStream out=null;
        try { out=file.startWrite(); out.write(bytes); file.finishWrite(out); }
        catch(IOException e) { if(out!=null) file.failWrite(out); throw e; }
    }
    private static VaultException failure(Exception e) { return new VaultException("The private journal could not be opened or saved. Unlock again. If the device key was lost, only an earlier export can recover entries; reset deletes this journal.",e); }
    public static String today() { return format().format(new Date()); }
    private static SimpleDateFormat format() { SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd",Locale.US); f.setTimeZone(TimeZone.getTimeZone("America/Costa_Rica")); f.setLenient(false); return f; }
    private static Date date(String value) {
        if(value==null||!value.matches("\\d{4}-\\d{2}-\\d{2}")) throw new IllegalArgumentException("Use a valid date.");
        try { Date d=format().parse(value); if(!format().format(d).equals(value)) throw new IllegalArgumentException("Use a valid date."); return d; } catch(java.text.ParseException e) { throw new IllegalArgumentException("Use a valid date."); }
    }
    private static void past(String v) { date(v); if(v.compareTo(today())>0) throw new IllegalArgumentException("Dates cannot be in the future."); }
    public static int days(String a,String b) {
        GregorianCalendar start=new GregorianCalendar(TimeZone.getTimeZone("UTC")); GregorianCalendar end=new GregorianCalendar(TimeZone.getTimeZone("UTC"));
        String[] x=a.split("-"),y=b.split("-"); start.clear(); end.clear(); start.set(Integer.parseInt(x[0]),Integer.parseInt(x[1])-1,Integer.parseInt(x[2])); end.set(Integer.parseInt(y[0]),Integer.parseInt(y[1])-1,Integer.parseInt(y[2])); return (int)((end.getTimeInMillis()-start.getTimeInMillis())/86400000L);
    }
    private static void validate(Snapshot s) {
        Set<String> ids=new HashSet<>(), dates=new HashSet<>();
        for(Period p:s.periods) {
            try { if(!UUID.fromString(p.id).toString().equals(p.id)) throw new Exception(); } catch(Exception e) { throw new IllegalArgumentException("Period id must be a UUID."); }
            if(p.pausedThrough!=null) {
                past(p.pausedThrough);
                if(p.endDate!=null || p.pausedThrough.compareTo(p.startDate)<0) throw new IllegalArgumentException("Invalid period pause.");
            }
            if(!ids.add(p.id)) throw new IllegalArgumentException("Duplicate period."); past(p.startDate); if(p.endDate!=null) { past(p.endDate); if(p.endDate.compareTo(p.startDate)<0) throw new IllegalArgumentException("End date must follow start date."); }
        }
        for(int i=0;i<s.periods.size();i++) for(int j=i+1;j<s.periods.size();j++) {
            Period a=s.periods.get(i),b=s.periods.get(j); String ae=a.endDate==null?today():a.endDate,be=b.endDate==null?today():b.endDate;
            if(a.startDate.compareTo(be)<=0&&b.startDate.compareTo(ae)<=0) throw new IllegalArgumentException("Periods cannot overlap.");
        }
        for(Observation o:s.observations) { past(o.date); if(!dates.add(o.date)) throw new IllegalArgumentException("Duplicate daily observation.");
            if(o.flow!=null&&!o.flow.isEmpty()&&!Arrays.asList("light","moderate","heavy","spotting").contains(o.flow)) throw new IllegalArgumentException("Choose a valid subjective flow.");
            if(o.pain!=null&&(o.pain<0||o.pain>10)) throw new IllegalArgumentException("Pain must be between 0 and 10.");
            for(String symptom:o.symptoms) if(symptom==null) throw new IllegalArgumentException("Invalid symptom.");
        }
    }
    private static JSONObject encode(Snapshot s) throws Exception {
        JSONArray ps=new JSONArray(),os=new JSONArray();
        for(Period p:s.periods) ps.put(new JSONObject().put("id",p.id).put("startDate",p.startDate).put("endDate",p.endDate==null?JSONObject.NULL:p.endDate).put("pausedThrough",p.pausedThrough).put("reviewedVersion",p.reviewedVersion));
        for(Observation o:s.observations) os.put(new JSONObject().put("date",o.date).put("flow",nullable(o.flow)).put("consistency",nullable(o.consistency)).put("pain",o.pain==null?JSONObject.NULL:o.pain).put("painLocation",nullable(o.painLocation)).put("symptoms",new JSONArray(o.symptoms)).put("notes",nullable(o.notes)).put("restored",o.restored));
        return new JSONObject().put("version",1).put("periods",ps).put("observations",os);
    }
    private static Object nullable(String s) { return s==null?JSONObject.NULL:s; }
    private static String string(JSONObject o,String k) throws Exception {Object v=o.get(k);if(!(v instanceof String))throw new IOException("Expected text field");return (String)v;}
    private static String string(JSONArray o,int k) throws Exception {Object v=o.get(k);if(!(v instanceof String))throw new IOException("Expected text element");return (String)v;}
    private static int integer(JSONObject o,String k) throws Exception {Object v=o.get(k);if(!(v instanceof Integer)&&!(v instanceof Long))throw new IOException("Expected integer field");long n=((Number)v).longValue();if(n<Integer.MIN_VALUE||n>Integer.MAX_VALUE)throw new IOException("Integer out of bounds");return (int)n;}
    private static boolean restored(JSONObject o) throws Exception {if(!o.has("restored"))return false;Object v=o.get("restored");if(!(v instanceof Boolean))throw new IOException("Expected provenance flag");return (Boolean)v;}
    private static String optional(JSONObject o,String k) throws Exception {Object v=o.get(k);if(v==JSONObject.NULL)return null;return string(o,k);}
    private static Snapshot decode(String json) throws Exception {
        JSONObject root=new JSONObject(json); if(integer(root,"version")!=1) throw new IOException("Unknown vault version");
        List<Period> ps=new ArrayList<>(); List<Observation> os=new ArrayList<>(); JSONArray pa=root.getJSONArray("periods"),oa=root.getJSONArray("observations");
        for(int i=0;i<pa.length();i++) { JSONObject p=pa.getJSONObject(i); ps.add(new Period(string(p,"id"),string(p,"startDate"),optional(p,"endDate"),p.has("pausedThrough")?string(p,"pausedThrough"):null,p.optLong("reviewedVersion",-1))); }
        for(int i=0;i<oa.length();i++) { JSONObject o=oa.getJSONObject(i); List<String> symptoms=new ArrayList<>(); JSONArray a=o.getJSONArray("symptoms"); for(int j=0;j<a.length();j++) symptoms.add(string(a,j)); os.add(new Observation(string(o,"date"),optional(o,"flow"),optional(o,"consistency"),o.isNull("pain")?null:integer(o,"pain"),optional(o,"painLocation"),symptoms,optional(o,"notes"),restored(o))); }
        Snapshot s=new Snapshot(ps,os); validate(s); return s;
    }
}
