import {test} from 'node:test';
import assert from 'node:assert/strict';
import {moderationProfile} from '../profile-projection.mjs';
test('moderation projection excludes all private and unknown fields',()=>{
 assert.deepEqual(moderationProfile({name:'Ana',role:'free',email:'private',sessionToken:'secret',blueEssence:100,registeredDevices:['secret'],newSecret:'secret'}),{name:'Ana',role:'free'});
});

test('legacy emails in display fields are not projected',()=>{
 assert.equal(moderationProfile({name:'private@example.com',role:'free'}).name,'Invocador');
});
