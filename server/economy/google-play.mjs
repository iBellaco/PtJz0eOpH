import {GoogleAuth} from 'google-auth-library';

const PUBLISHER_SCOPE = 'https://www.googleapis.com/auth/androidpublisher';
const auth = new GoogleAuth({scopes: [PUBLISHER_SCOPE]});

async function publisherRequest({packageName, productId, purchaseToken, method = 'GET', suffix = ''}) {
  const client = await auth.getClient();
  const base = `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${encodeURIComponent(packageName)}/purchases/products/${encodeURIComponent(productId)}/tokens/${encodeURIComponent(purchaseToken)}`;
  return client.request({url: `${base}${suffix}`, method});
}

export async function verifyEssencePurchase({packageName, productId, purchaseToken}) {
  const response = await publisherRequest({packageName, productId, purchaseToken});
  return response.data ?? {};
}

export async function consumeEssencePurchase({packageName, productId, purchaseToken}) {
  await publisherRequest({packageName, productId, purchaseToken, method: 'POST', suffix: ':consume'});
}
