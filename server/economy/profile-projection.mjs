// Explicit allowlist: never copy email, balances, device IDs or session tokens.
export function moderationProfile(data) {
  const result = Object.fromEntries(['name','role','secondaryRole','banned','isVerified','verified'].filter(k =>
    typeof data?.[k] === 'string' || typeof data?.[k] === 'boolean').map(k => [k, data[k]]));
  if (typeof result.name !== 'string' || !/^[A-Za-z0-9ÁÉÍÓÚÜÑáéíóúüñÀÂÃÊÔÕÇàâãêôõç_ -]{3,24}$/.test(result.name)) result.name = 'Invocador';
  return result;
}
export async function syncModerationProfile(db, uid) {
  return db.runTransaction(async tx => {
    const source = await tx.get(db.doc(`users/${uid}`));
    const target = db.doc(`moderation_profiles/${uid}`);
    if (source.exists) tx.set(target, moderationProfile(source.data()));
    else tx.delete(target);
  });
}
