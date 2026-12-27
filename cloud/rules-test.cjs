const {initializeTestEnvironment,assertFails,assertSucceeds}=require('@firebase/rules-unit-testing');
const {doc,collection,serverTimestamp,setDoc,getDoc,getDocs,deleteDoc}=require('firebase/firestore');
const fs=require('node:fs');
(async()=>{
  const env=await initializeTestEnvironment({projectId:'demo-kadr',firestore:{host:'127.0.0.1',port:8787,rules:fs.readFileSync('firestore.rules','utf8')}});
  try {
    await env.clearFirestore();
    const guest=env.unauthenticatedContext().firestore();
    const db=(uid,verified=true)=>env.authenticatedContext(uid,{email_verified:verified}).firestore();
    const one=db('one'),two=db('two'),admin=db('staff'),pending=db('pending',false);
    const profile='users/one',feed='public/feed',report='reports/'+'b'.repeat(64),data={payload:'{}'};
    const pass=assertSucceeds, deny=assertFails;
    await env.withSecurityRulesDisabled(async ctx=>setDoc(doc(ctx.firestore(),'admins/staff'),{role:'admin'}));
    await pass(setDoc(doc(one,profile),data));await pass(getDoc(doc(one,profile)));
    for(const stranger of [guest,two,pending,admin]){
      await deny(getDoc(doc(stranger,profile)));await deny(setDoc(doc(stranger,profile),data));
    }
    await deny(setDoc(doc(pending,'users/pending'),data));
    await deny(setDoc(doc(one,'admins/one'),data));await deny(getDocs(collection(admin,'users')));
    await deny(setDoc(doc(one,feed),data));await pass(setDoc(doc(admin,feed),data));await pass(getDoc(doc(guest,feed)));
    const r={...data,at:serverTimestamp(),uid:'one'};
    await deny(setDoc(doc(two,report),r));await pass(setDoc(doc(one,report),r));await deny(setDoc(doc(one,report),r));
    await deny(getDocs(collection(one,'reports')));await pass(getDocs(collection(admin,'reports')));
    await deny(deleteDoc(doc(one,report)));await pass(deleteDoc(doc(admin,report)));await pass(deleteDoc(doc(one,profile)));
    console.log('PASS · Firestore roles, guest, private profiles, review queue, duplicate and spoofed reports');
  }finally{await env.cleanup()}
})().catch(e=>{console.error(e);process.exitCode=1})
