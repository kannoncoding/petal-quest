// Development only. Never log tokens, credentials, private payloads or response bodies.
import { JWT } from "npm:google-auth-library@10.3.0";
const DEVELOPMENT = "https://hijtwgugzzpjjkuutyfy.supabase.co";
const FIREBASE_PROJECT = "petal-quest-dev";
const TEXT = "High pain levels today - please check in";
async function matchesSecret(actual: string, expected: string) {
  const encoder = new TextEncoder();
  const hashes = await Promise.all([actual,expected].map(x=>crypto.subtle.digest("SHA-256",encoder.encode(x))));
  const a=new Uint8Array(hashes[0]),b=new Uint8Array(hashes[1]);let delta=0;
  for(let i=0;i<a.length;i++) delta|=a[i]^b[i];return delta===0;
}
Deno.serve(async (request: Request) => {
  const reply=(status:number,value:object)=>Response.json(value,{status});
  if(request.method!=="POST") return reply(405,{status:"method_not_allowed"});
  const secret=Deno.env.get("PETAL_CHECKIN_WORKER_SECRET")||"";
  if(secret.length<32) return reply(503,{status:"not_configured"});
  if(!await matchesSecret(request.headers.get("x-petal-worker-key")||"",secret)) return reply(401,{status:"unauthorized"});
  const base=Deno.env.get("SUPABASE_URL"),key=Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")||"";
  if(base!==DEVELOPMENT || !key) return reply(503,{status:"not_configured"});
  async function rpc(name:string,args:object) {
    const response=await fetch(`${DEVELOPMENT}/rest/v1/rpc/${name}`,{method:"POST",redirect:"error",signal:AbortSignal.timeout(15000),
      headers:{apikey:key,Authorization:`Bearer ${key}`,"Content-Type":"application/json"},body:JSON.stringify(args)});
    if(!response.ok) throw new Error("RPC unavailable");return await response.json();
  }
  try {
    const account=JSON.parse(Deno.env.get("PETAL_FCM_SERVICE_ACCOUNT_JSON")||"{}");
    if(account.project_id!==FIREBASE_PROJECT || account.type!=="service_account" || typeof account.client_email!=="string" || typeof account.private_key!=="string") return reply(503,{status:"not_configured"});
    // Acquire credentials before taking the existing bounded five-minute leases.
    const client=new JWT({email:account.client_email,key:account.private_key,scopes:["https://www.googleapis.com/auth/firebase.messaging"]});
    const access=await client.getAccessToken();if(!access.token) return reply(503,{status:"push_unavailable"});
    const batch=await rpc("claim_high_pain_push",{p_limit:5});let completed=0,retry=0;
    if(!Array.isArray(batch.deliveries)) throw new Error("Invalid lease batch");
    for(const lease of batch.deliveries) {
      let success=false;
      try {
        const current=await rpc("authorize_high_pain_push",{p_delivery_id:lease.delivery_id,p_lease_id:lease.lease_id});
        if(typeof current.authorized!=="boolean") throw new Error("Invalid authorization");
        if(!current.authorized) success=true; // Obsolete/revoked deliveries are terminal, not displayed.
        else if(Array.isArray(current.destinations)) {
          success=true;
          for(const destination of current.destinations) {
            // Tokens from claim are never trusted. Recheck this precise binding
            // immediately before each send, including siblings in the same lease.
            const d=await rpc("authorize_high_pain_push",{p_delivery_id:lease.delivery_id,p_lease_id:lease.lease_id,
              p_installation_id:destination.installation_id,p_binding_id:destination.binding_id});
            if(typeof d.authorized!=="boolean") throw new Error("Invalid destination authorization");
            if(!d.authorized) continue;
            const eventDate=typeof d.local_date==="string" && /^\d{4}-\d{2}-\d{2}$/.test(d.local_date)?d.local_date:"";
            const expiry=eventDate?Date.parse(`${eventDate}T00:00:00-06:00`)+86400000:NaN;
            const ttl=Math.max(0,Math.min(86400,Math.floor((expiry-Date.now())/1000)));
            if(d.push_text!==TEXT || !Number.isFinite(expiry) || ttl<=0 || typeof d.token!=="string" || d.token.length<1 || d.token.length>4096) { success=false;continue; }
            const response=await fetch(`https://fcm.googleapis.com/v1/projects/${FIREBASE_PROJECT}/messages:send`,{method:"POST",redirect:"error",signal:AbortSignal.timeout(15000),
              headers:{Authorization:`Bearer ${access.token}`,"Content-Type":"application/json"},body:JSON.stringify({message:{token:d.token,
                data:{kind:"parent_checkin",event_id:lease.delivery_id,recipient_user_id:d.recipient_user_id,
                  family_id:d.family_id,teen_id:d.teen_id,installation_id:d.installation_id,binding_id:d.binding_id,
                  checkin_text:TEXT,local_date:eventDate,expires_at_epoch:String(Math.floor(expiry/1000))},
                android:{priority:"HIGH",ttl:`${ttl}s`,collapse_key:`checkin-${lease.delivery_id}`}}})});
            if(!response.ok) {
              let invalid=false;
              if(response.status===404) { const body=await response.json().catch(()=>null);invalid=body?.error?.details?.some((x:{"@type"?:string;errorCode?:string})=>x["@type"]==="type.googleapis.com/google.firebase.fcm.v1.FcmError" && x.errorCode==="UNREGISTERED")===true; }
              if(!invalid) success=false;
            }
            await response.body?.cancel().catch(()=>{});
          }
        }
      } catch { success=false; }
      const result=await rpc("complete_high_pain_push",{p_delivery_id:lease.delivery_id,p_lease_id:lease.lease_id,p_success:success});
      if(success && result.status==="done") completed++;else retry++;
    }
    return reply(200,{status:"processed",completed,retry});
  } catch {return reply(503,{status:"push_unavailable"});}
});
