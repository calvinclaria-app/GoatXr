const test = require('node:test');
const assert = require('node:assert/strict');
const http = require('node:http');

const { app, validateVpsSpecs, computePlatformFeeCents } = require('../index');

function startTestServer() {
  return new Promise((resolve) => {
    const server = http.createServer(app);
    server.listen(0, '127.0.0.1', () => {
      const address = server.address();
      resolve({ server, baseUrl: `http://127.0.0.1:${address.port}` });
    });
  });
}

test('computePlatformFeeCents uses integer arithmetic and honors commission percentage', () => {
  assert.equal(computePlatformFeeCents(1000, 10), 100);
  assert.equal(computePlatformFeeCents(1999, 12), 240);
  assert.equal(computePlatformFeeCents(0, 10), 0);
});

test('validateVpsSpecs validates hardware bounds and rejects extreme or invalid specs', () => {
  const valid = validateVpsSpecs({
    cpuCores: 4,
    ramGb: 16,
    storageGb: 200,
    storageType: 'NVMe',
    networkSpeed: '10 Gbps',
    virtualizationType: 'KVM',
    rootAccessIncluded: true,
    billingPeriod: 'Monthly',
    availabilityStatus: 'IN_STOCK',
  });
  assert.equal(valid.ok, true);
  assert.equal(valid.sanitized.cpuCores, 4);
  assert.equal(valid.sanitized.ramGb, 16);

  const invalidCpu = validateVpsSpecs({ cpuCores: 0, ramGb: 4, storageGb: 40 });
  assert.equal(invalidCpu.ok, false);

  const invalidVirt = validateVpsSpecs({
    cpuCores: 2,
    ramGb: 4,
    storageGb: 40,
    virtualizationType: 'UNKNOWN_HV',
  });
  assert.equal(invalidVirt.ok, false);
});

test('HTTP endpoints report honest v5.0 health, VPS spec validation, and fail-closed auth', async (t) => {
  const { server, baseUrl } = await startTestServer();
  t.after(() => server.close());

  const healthRes = await fetch(`${baseUrl}/v1/health`);
  assert.equal(healthRes.status, 200);
  const healthJson = await healthRes.json();
  assert.equal(healthJson.status, 'ok');
  assert.equal(healthJson.version, '5.0.0');

  const validSpecRes = await fetch(`${baseUrl}/v1/marketplace/validate-vps`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ cpuCores: 8, ramGb: 32, storageGb: 500, virtualizationType: 'KVM' }),
  });
  assert.equal(validSpecRes.status, 200);
  const validSpecJson = await validSpecRes.json();
  assert.equal(validSpecJson.ok, true);

  const badSpecRes = await fetch(`${baseUrl}/v1/marketplace/validate-vps`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ cpuCores: 9999, ramGb: 2, storageGb: 20 }),
  });
  assert.equal(badSpecRes.status, 400);

  // Unauthenticated checkout or inquiry requests must fail closed with 401
  const unauthCheckout = await fetch(`${baseUrl}/v1/payments/stripe/checkout`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ listingId: 'lst_1' }),
  });
  assert.equal(unauthCheckout.status, 401);

  const unauthInquiry = await fetch(`${baseUrl}/v1/inquiries`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ listingId: 'lst_1', message: 'Hello?' }),
  });
  assert.equal(unauthInquiry.status, 401);
});
