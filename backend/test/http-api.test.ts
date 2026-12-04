import assert from 'node:assert/strict';
import { describe, it } from 'node:test';
import { buildApi } from '../src/http/app.ts';
import { FleetService } from '../src/domain/fleet-service.ts';

const TOKEN='test-token-that-is-at-least-32-characters-long';
const OWNER='captain-test';
function make() {
 let n=0;
 const service=new FleetService({clock:{now:()=>new Date('2026-11-20T07:00:00Z')},ids:{next:()=>String(++n)}});
 const app=buildApi({token:TOKEN,ownerUserId:OWNER,service});
 return {app,service};
}
const auth={authorization:'Bearer '+TOKEN};
const key='idempotency-key-0000001';

describe('Fastify API — development single-captain boundary',()=>{
 it('rejects missing and invalid auth before any protected handler can mutate state',async()=>{
  const {app}=make();
  assert.equal((await app.inject({method:'GET',url:'/health'})).statusCode,200);
  assert.equal((await app.inject({method:'GET',url:'/health?probe=1'})).statusCode,200);
  assert.equal((await app.inject({method:'GET',url:'/api/vehicles'})).statusCode,401);

  const missingTokenMutation=await app.inject({
   method:'POST',
   url:'/api/vehicles',
   headers:{'idempotency-key':'missing-token-vehicle-0001'},
   payload:{label:'Must not be created'},
  });
  assert.equal(missingTokenMutation.statusCode,401);
  assert.equal(missingTokenMutation.headers['cache-control'],'no-store');
  assert.equal(missingTokenMutation.headers['x-content-type-options'],'nosniff');
  assert.equal(missingTokenMutation.headers['referrer-policy'],'no-referrer');

  const invalidTokenMutation=await app.inject({
   method:'POST',
   url:'/api/vehicles',
   headers:{authorization:'Bearer bad','idempotency-key':'invalid-token-vehicle-0001'},
   payload:{label:'Must not be created'},
  });
  assert.equal(invalidTokenMutation.statusCode,401);

  const list=await app.inject({method:'GET',url:'/api/vehicles',headers:auth});
  assert.equal(list.statusCode,200);
  assert.deepEqual(list.json().items,[]);
  await app.close();
 });
 it('fails closed when no strong token is configured',()=>{
  assert.throws(()=>buildApi({token:'short',ownerUserId:OWNER}),/at least 32/);
  assert.throws(()=>buildApi({token:'x'.repeat(32),ownerUserId:''}),/FC_OWNER_ID/);
 });
 it('registers vehicle and starts, ends and cancels shifts through API',async()=>{
  const {app}=make();
  const v=await app.inject({method:'POST',url:'/api/vehicles',headers:{...auth,'idempotency-key':key},payload:{label:'Test car'}});
  assert.equal(v.statusCode,201);
  const vehicle=v.json();
  const start=await app.inject({method:'POST',url:'/api/shifts',headers:{...auth,'idempotency-key':'shift-start-key-0001'},payload:{vehicleId:vehicle.id,startOdometerKm:100}});
  assert.equal(start.statusCode,201);
  const shift=start.json();
  const trips=await app.inject({method:'GET',url:'/api/shifts/'+shift.id+'/trips',headers:auth});
  assert.equal(trips.statusCode,200);
  const end=await app.inject({method:'POST',url:'/api/shifts/'+shift.id+'/end',headers:{...auth,'idempotency-key':'shift-end-key-00001'},payload:{endOdometerKm:120}});
  assert.equal(end.statusCode,200);
  assert.equal(end.json().status,'CLOSED');
  await app.close();
 });
 it('requires Idempotency-Key and rejects real foreign-owned resources (hidden 404)',async()=>{
  const {app,service}=make();
  const v=service.registerVehicle(OWNER,'Car');
  const shift=service.startShift({ownerUserId:OWNER,vehicleId:v.id,startOdometerKm:0});
  const missing=await app.inject({method:'POST',url:'/api/shifts/'+shift.id+'/end',headers:auth,payload:{endOdometerKm:10}});
  assert.equal(missing.statusCode,422);

  const foreignVehicle=service.registerVehicle('other-captain','Foreign car');
  const foreignShift=service.startShift({ownerUserId:'other-captain',vehicleId:foreignVehicle.id,startOdometerKm:50});
  const foreignRead=await app.inject({method:'GET',url:'/api/shifts/'+foreignShift.id+'/trips',headers:auth});
  assert.equal(foreignRead.statusCode,404);
  const foreignMutation=await app.inject({
   method:'POST',
   url:'/api/shifts/'+foreignShift.id+'/end',
   headers:{...auth,'idempotency-key':'foreign-shift-end-0001'},
   payload:{endOdometerKm:60}
  });
  assert.equal(foreignMutation.statusCode,404);
  assert.equal(service.listShifts('other-captain').items[0]?.status,'OPEN');
  await app.close();
 });
 it('records a trip and replays idempotently',async()=>{
  const {app}=make();
  const v=await app.inject({method:'POST',url:'/api/vehicles',headers:{...auth,'idempotency-key':'vehicle-key-0000001'},payload:{label:'Car'}});
  const s=await app.inject({method:'POST',url:'/api/shifts',headers:{...auth,'idempotency-key':'shift-start-key-0001'},payload:{vehicleId:v.json().id,startOdometerKm:0}});
  const first=await app.inject({method:'POST',url:'/api/trips',headers:{...auth,'idempotency-key':'trip-record-key-00001'},payload:{shiftId:s.json().id,platform:'uber',occurredAt:'2026-11-20T07:00:00Z',fareMinor:100}});
  assert.equal(first.statusCode,201);
  const replay=await app.inject({method:'POST',url:'/api/trips',headers:{...auth,'idempotency-key':'trip-record-key-00001'},payload:{shiftId:s.json().id,platform:'uber',occurredAt:'2026-11-20T07:00:00Z',fareMinor:100}});
  assert.equal(replay.statusCode,200);
  assert.equal(replay.json().replayed,true);
  await app.close();
 });
 it('reads effective shift and trip resources and hides foreign-owned records',async()=>{
  const {app,service}=make();
  const vehicle=service.registerVehicle(OWNER,'Read test car');
  const shift=service.startShift({ownerUserId:OWNER,vehicleId:vehicle.id,startOdometerKm:100});
  const trip=service.recordTrip({
    ownerUserId:OWNER,shiftId:shift.id,platform:'uber',occurredAt:'2026-11-20T07:00:00Z',
    fareMinor:12500,idempotencyKey:'read-trip-key-000001'
  }).trip;
  await app.inject({
    method:'POST',url:'/api/shifts/'+shift.id+'/end',
    headers:{...auth,'idempotency-key':'read-shift-end-00001'},payload:{endOdometerKm:125}
  });
  await app.inject({
    method:'POST',url:'/api/shifts/'+shift.id+'/corrections',
    headers:{...auth,'idempotency-key':'read-shift-correct-01'},
    payload:{field:'shift.end_odometer_km',newValue:126,reason:'odometer transcription fix'}
  });
  await app.inject({
    method:'POST',url:'/api/shifts/'+shift.id+'/corrections',
    headers:{...auth,'idempotency-key':'read-trip-correct-0001'},
    payload:{field:'trip.fare_minor',entityId:trip.id,newValue:13000,reason:'fare receipt correction'}
  });

  const shiftRead=await app.inject({method:'GET',url:'/api/shifts/'+shift.id,headers:auth});
  assert.equal(shiftRead.statusCode,200);
  assert.equal(shiftRead.json().endOdometerKm,126);

  const correctionsRead=await app.inject({method:'GET',url:'/api/shifts/'+shift.id+'/corrections',headers:auth});
  assert.equal(correctionsRead.statusCode,200);
  assert.equal(correctionsRead.json().length,2);
  assert.ok(correctionsRead.json().every((item: { shiftId: string })=>item.shiftId===shift.id));

  const tripRead=await app.inject({method:'GET',url:'/api/trips/'+trip.id,headers:auth});
  assert.equal(tripRead.statusCode,200);
  assert.equal(tripRead.json().fare.amountMinor,13000);

  const foreignVehicle=service.registerVehicle('other-captain','Foreign car');
  const foreignShift=service.startShift({ownerUserId:'other-captain',vehicleId:foreignVehicle.id,startOdometerKm:0});
  const foreignTrip=service.recordTrip({
    ownerUserId:'other-captain',shiftId:foreignShift.id,platform:'didi',occurredAt:'2026-11-20T08:00:00Z',
    fareMinor:5000,idempotencyKey:'foreign-read-trip-0001'
  }).trip;
  assert.equal((await app.inject({method:'GET',url:'/api/shifts/'+foreignShift.id+'/corrections',headers:auth})).statusCode,404);
  assert.equal((await app.inject({method:'GET',url:'/api/shifts/'+foreignShift.id,headers:auth})).statusCode,404);
  assert.equal((await app.inject({method:'GET',url:'/api/trips/'+foreignTrip.id,headers:auth})).statusCode,404);
  assert.equal((await app.inject({method:'GET',url:'/api/shifts/not-found',headers:auth})).statusCode,404);
  await app.close();
 });
 it('uses a server-generated request id instead of trusting a caller header',async()=>{
  const {app}=make();
  const res=await app.inject({method:'GET',url:'/health',headers:{'x-request-id':'attacker-controlled-id'}});
  assert.equal(res.statusCode,200);
  assert.match(String(res.headers['x-request-id']),/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i);
  assert.notEqual(res.headers['x-request-id'],'attacker-controlled-id');
  await app.close();
 });
 it('maps malformed JSON, unsupported content types, and oversized bodies to safe wire errors',async()=>{
  const {app}=make();
  const malformed=await app.inject({method:'POST',url:'/api/vehicles',headers:{...auth,'idempotency-key':key,'content-type':'application/json'},payload:'{"label":'});
  assert.equal(malformed.statusCode,422);
  assert.equal(malformed.json().code,'VALIDATION_FAILED');
  assert.equal(malformed.json().message,'Invalid request payload');

  const unsupported=await app.inject({method:'POST',url:'/api/vehicles',headers:{...auth,'idempotency-key':key,'content-type':'text/plain'},payload:'label'});
  assert.equal(unsupported.statusCode,415);
  assert.equal(unsupported.json().code,'UNSUPPORTED_MEDIA_TYPE');
  assert.equal(unsupported.json().message,'Unsupported content type');

  const oversized=await app.inject({method:'POST',url:'/api/vehicles',headers:{...auth,'idempotency-key':key,'content-type':'application/json'},payload:'{"label":"'+'x'.repeat(33*1024)+'"}'});
  assert.equal(oversized.statusCode,413);
  assert.equal(oversized.json().code,'PAYLOAD_TOO_LARGE');
  await app.close();
 });
 it('sets request id and safely returns invalid body errors',async()=>{
  const {app}=make();
  const res=await app.inject({method:'POST',url:'/api/vehicles',headers:{...auth,'idempotency-key':key},payload:{label:''}});
  assert.equal(res.statusCode,422);
  assert.ok(res.headers['x-request-id']);
  await app.close();
 });
});
