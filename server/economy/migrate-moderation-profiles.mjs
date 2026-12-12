// Explicit operational migration after deploying the projection trigger.
import {initializeApp} from 'firebase-admin/app';
import {getFirestore} from 'firebase-admin/firestore';
import {syncModerationProfile} from './profile-projection.mjs';
initializeApp();
const db=getFirestore();
let cursor;
do {
  let query=db.collection('users').orderBy('__name__').limit(100);
  if(cursor) query=query.startAfter(cursor);
  const page=await query.get();
  for(const row of page.docs) await syncModerationProfile(db,row.id);
  cursor=page.size===100 ? page.docs.at(-1) : null;
} while(cursor);
