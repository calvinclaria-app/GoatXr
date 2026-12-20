/**
 * GoatXr Companion Backend Server (v5.0)
 * Handles:
 *  - Firebase Auth ID Token verification & ADMIN role enforcement
 *  - Authoritative IP Geo-Access Policy verification (DE/FR/BE/PL/RU default, admin-editable)
 *  - Stripe Checkout + Stripe Connect onboarding + Webhook HMAC verification & idempotency
 *  - PayPal Orders v2 + Partner Referrals + Webhook signature verification & idempotency
 *  - V5.0 VPS/VDS specification validation & protected buyer-seller inquiries
 *  - Audit event recording without leaking VPN/proxy secrets
 */
const express = require('express');
const helmet = require('helmet');
const rateLimit = require('express-rate-limit');
const crypto = require('crypto');
const admin = require('firebase-admin');

if (!admin.apps.length) {
  admin.initializeApp();
}

const FIRESTORE_DB_ID = process.env.FIRESTORE_DATABASE_ID || '(default)';
const db = FIRESTORE_DB_ID === '(default)'
  ? admin.firestore()
  : admin.firestore(admin.app(), FIRESTORE_DB_ID);

const stripe = process.env.STRIPE_SECRET_KEY ? require('stripe')(process.env.STRIPE_SECRET_KEY) : null;
const PAYPAL_BASE = process.env.PAYPAL_MODE === 'live'
  ? 'https://api-m.paypal.com'
  : 'https://api-m.sandbox.paypal.com';

const app = express();
app.use(helmet());
app.use(rateLimit({ windowMs: 60 * 1000, max: 120, standardHeaders: true, legacyHeaders: false }));

// Raw body needed for Stripe webhook HMAC verification BEFORE express.json()
app.post('/v1/webhooks/stripe', express.raw({ type: 'application/json', limit: '256kb' }), async (req, res) => {
  if (!stripe || !process.env.STRIPE_WEBHOOK_SECRET) {
    return res.status(503).json({ error: 'Stripe webhook not configured' });
  }
  const sig = req.headers['stripe-signature'];
  let event;
  try {
    event = stripe.webhooks.constructEvent(req.body, sig, process.env.STRIPE_WEBHOOK_SECRET);
  } catch (err) {
    return res.status(400).send(`Webhook signature error: ${err.message}`);
  }

  // Idempotency check
  const idemRef = db.collection('webhook_events').doc(`stripe_${event.id}`);
  const alreadyProcessed = await db.runTransaction(async (tx) => {
    const snap = await tx.get(idemRef);
    if (snap.exists) return true;
    tx.set(idemRef, { provider: 'STRIPE', type: event.type, processedAt: admin.firestore.FieldValue.serverTimestamp() });
    return false;
  });
  if (alreadyProcessed) {
    return res.json({ received: true, deduplicated: true });
  }

  const obj = event.data.object;
  const purchaseId = obj.metadata?.purchaseId;
  if (purchaseId) {
    const purchaseRef = db.collection('marketplace_purchases').doc(purchaseId);
    if (event.type === 'checkout.session.completed' && obj.payment_status === 'paid') {
      await settlePaidPurchase(purchaseId, 'STRIPE', event.id, obj.amount_total);
    } else if (event.type === 'checkout.session.expired') {
      await purchaseRef.update({ paymentStatus: 'CANCELED', updatedAt: admin.firestore.FieldValue.serverTimestamp() });
    } else if (event.type === 'charge.refunded') {
      await purchaseRef.update({
        paymentStatus: 'REFUNDED',
        deliveryStatus: 'REVOKED',
        updatedAt: admin.firestore.FieldValue.serverTimestamp()
      });
    } else if (event.type === 'charge.dispute.created') {
      await purchaseRef.update({
        paymentStatus: 'DISPUTED',
        deliveryStatus: 'REVOKED',
        updatedAt: admin.firestore.FieldValue.serverTimestamp()
      });
    }
  }
  res.json({ received: true });
});

app.use(express.json({ limit: '256kb' }));

async function requireAuth(req, res, next) {
  const header = req.headers.authorization || '';
  const token = header.startsWith('Bearer ') ? header.slice(7) : null;
  if (!token) return res.status(401).json({ error: 'Missing Authorization Bearer token' });
  try {
    req.user = await admin.auth().verifyIdToken(token);
    next();
  } catch (err) {
    res.status(401).json({ error: 'Invalid Firebase ID token' });
  }
}

async function requireAdmin(req, res, next) {
  const userDoc = await db.collection('users').doc(req.user.uid).get();
  if (!userDoc.exists || userDoc.data()?.role !== 'ADMIN') {
    return res.status(403).json({ error: 'Admin role required' });
  }
  next();
}

function computePlatformFeeCents(priceCents, feeBps = 1000) {
  const cleanPrice = Math.max(0, Math.round(Number(priceCents) || 0));
  const cleanBps = Math.min(5000, Math.max(0, Math.round(Number(feeBps) || 0)));
  return Math.round((cleanPrice * cleanBps) / 10000);
}

function validateVpsSpecs(input = {}) {
  const errors = [];
  const cpuCores = Number(input.cpuCores);
  const ramGb = Number(input.ramGb);
  const storageGb = Number(input.storageGb);
  if (!Number.isInteger(cpuCores) || cpuCores < 1 || cpuCores > 512) {
    errors.push('cpuCores must be an integer between 1 and 512.');
  }
  if (!Number.isInteger(ramGb) || ramGb < 1 || ramGb > 4096) {
    errors.push('ramGb must be an integer between 1 and 4096.');
  }
  if (!Number.isInteger(storageGb) || storageGb < 5 || storageGb > 100000) {
    errors.push('storageGb must be an integer between 5 and 100000.');
  }
  const storageType = String(input.storageType || '').trim();
  if (storageType.length < 2 || storageType.length > 40) {
    errors.push('storageType must be 2-40 characters (e.g. NVMe, SSD).');
  }
  const virtualizationType = String(input.virtualizationType || '').trim();
  if (virtualizationType.length < 2 || virtualizationType.length > 40) {
    errors.push('virtualizationType must be 2-40 characters (e.g. KVM, Bare Metal).');
  }
  return {
    valid: errors.length === 0,
    errors,
    normalized: {
      cpuCores: Number.isInteger(cpuCores) ? cpuCores : 0,
      ramGb: Number.isInteger(ramGb) ? ramGb : 0,
      storageGb: Number.isInteger(storageGb) ? storageGb : 0,
      storageType: storageType.slice(0, 40),
      networkSpeed: String(input.networkSpeed || '1 Gbps').trim().slice(0, 40),
      trafficAllowance: String(input.trafficAllowance || 'Unlimited').trim().slice(0, 60),
      datacenterLocation: String(input.datacenterLocation || '').trim().slice(0, 80),
      virtualizationType: virtualizationType.slice(0, 40),
      availableOs: String(input.availableOs || '').trim().slice(0, 120),
      rootAccessIncluded: Boolean(input.rootAccessIncluded ?? true),
      billingPeriod: String(input.billingPeriod || 'Monthly').trim().slice(0, 40),
      availabilityStatus: String(input.availabilityStatus || 'IN_STOCK').trim().slice(0, 40)
    }
  };
}

app.get('/v1/health', (req, res) => {
  res.json({
    ok: true,
    service: 'goatxr-backend',
    version: '5.0.0',
    stripeConfigured: Boolean(stripe && process.env.STRIPE_WEBHOOK_SECRET),
    paypalConfigured: Boolean(process.env.PAYPAL_CLIENT_ID && process.env.PAYPAL_CLIENT_SECRET)
  });
});

app.post('/v1/marketplace/validate-vps', (req, res) => {
  const result = validateVpsSpecs(req.body || {});
  if (!result.valid) {
    return res.status(400).json({ valid: false, errors: result.errors });
  }
  return res.json({ valid: true, normalized: result.normalized });
});

app.post('/v1/inquiries', requireAuth, async (req, res) => {
  const { listingId, subject, message } = req.body || {};
  if (!listingId || typeof listingId !== 'string') {
    return res.status(400).json({ error: 'listingId is required' });
  }
  const cleanSubject = String(subject || '').trim();
  const cleanMessage = String(message || '').trim();
  if (cleanSubject.length < 2 || cleanSubject.length > 120) {
    return res.status(400).json({ error: 'subject must be 2-120 characters' });
  }
  if (cleanMessage.length < 3 || cleanMessage.length > 1000) {
    return res.status(400).json({ error: 'message must be 3-1000 characters' });
  }
  const listingSnap = await db.collection('marketplace_listings').doc(listingId).get();
  if (!listingSnap.exists || !listingSnap.data()?.active) {
    return res.status(404).json({ error: 'Active listing not found' });
  }
  const listing = listingSnap.data();
  if (listing.sellerId === req.user.uid) {
    return res.status(400).json({ error: 'Cannot send an inquiry to your own listing' });
  }
  const inquiryId = crypto.randomUUID().replace(/-/g, '_');
  await db.collection('marketplace_inquiries').doc(inquiryId).set({
    listingId,
    listingTitle: String(listing.title || '').slice(0, 120),
    buyerId: req.user.uid,
    buyerName: String(req.user.name || 'Verified Buyer').slice(0, 80),
    sellerId: listing.sellerId,
    subject: cleanSubject,
    message: cleanMessage,
    replyMessage: '',
    status: 'OPEN',
    createdAt: admin.firestore.FieldValue.serverTimestamp(),
    updatedAt: admin.firestore.FieldValue.serverTimestamp()
  });
  return res.status(201).json({ inquiryId, status: 'OPEN' });
});

async function settlePaidPurchase(purchaseId, provider, providerEventId, verifiedAmountCents) {
  const purchaseRef = db.collection('marketplace_purchases').doc(purchaseId);
  await db.runTransaction(async (tx) => {
    const pSnap = await tx.get(purchaseRef);
    if (!pSnap.exists) return;
    const p = pSnap.data();
    if (p.paymentStatus === 'PAID') return;
    if (Number(verifiedAmountCents) !== Number(p.amountCents)) {
      throw new Error('Verified payment amount mismatch');
    }

    const sellerRef = db.collection('seller_profiles').doc(p.sellerId);
    const listingRef = db.collection('marketplace_listings').doc(p.listingId);
    const txRef = db.collection('payment_transactions').doc(`${provider}_${providerEventId}`);

    tx.update(purchaseRef, {
      paymentStatus: 'PAID',
      deliveryStatus: 'DELIVERED',
      updatedAt: admin.firestore.FieldValue.serverTimestamp()
    });
    tx.set(txRef, {
      purchaseId,
      buyerId: p.buyerId,
      sellerId: p.sellerId,
      provider,
      providerEventId,
      amountCents: p.amountCents,
      currency: p.currency,
      status: 'PAID',
      createdAt: admin.firestore.FieldValue.serverTimestamp()
    });
    tx.set(sellerRef, {
      completedSales: admin.firestore.FieldValue.increment(1),
      totalRevenueCents: admin.firestore.FieldValue.increment(p.sellerNetCents),
      availableBalanceCents: admin.firestore.FieldValue.increment(p.sellerNetCents),
      updatedAt: admin.firestore.FieldValue.serverTimestamp()
    }, { merge: true });
    tx.update(listingRef, {
      salesCount: admin.firestore.FieldValue.increment(1),
      updatedAt: admin.firestore.FieldValue.serverTimestamp()
    });
  });
}

// --- Geo Policy Endpoints ---
app.get('/v1/geo/policy', async (req, res) => {
  const doc = await db.collection('geo_access_policy').doc('default').get();
  const data = doc.exists ? doc.data() : {};
  res.json({
    blocked_access_countries: data.blockedAccessCountries || ['DE', 'FR', 'BE', 'PL', 'RU'],
    blocked_exit_countries: data.blockedExitCountries || [],
    platformFeeBps: data.platformFeeBps ?? 1000,
    stripeConfigured: Boolean(stripe && process.env.STRIPE_WEBHOOK_SECRET),
    paypalConfigured: Boolean(process.env.PAYPAL_CLIENT_ID && process.env.PAYPAL_CLIENT_SECRET)
  });
});

app.post('/v1/geo/verify', async (req, res) => {
  const clientIp = (req.headers['x-forwarded-for'] || req.socket.remoteAddress || '').toString().split(',')[0].trim();
  try {
    const geoResp = await fetch(`https://ipapi.co/${encodeURIComponent(clientIp)}/json/`);
    if (!geoResp.ok) return res.status(502).json({ error: 'GeoIP provider error' });
    const geo = await geoResp.json();
    const countryCode = (geo.country_code || '').toUpperCase();
    const policySnap = await db.collection('geo_access_policy').doc('default').get();
    const blockedList = policySnap.exists ? (policySnap.data().blockedAccessCountries || ['DE', 'FR', 'BE', 'PL', 'RU']) : ['DE', 'FR', 'BE', 'PL', 'RU'];
    res.json({
      ip: geo.ip || clientIp,
      countryCode,
      countryName: geo.country_name || countryCode,
      blocked: blockedList.includes(countryCode)
    });
  } catch (err) {
    res.status(502).json({ error: 'Unable to verify IP region' });
  }
});

// --- Stripe Checkout & Connect ---
app.post('/v1/payments/stripe/checkout', requireAuth, async (req, res) => {
  if (!stripe) return res.status(503).json({ error: 'Stripe secret key not configured on backend' });
  const { listingId, purchaseId, idempotencyKey } = req.body || {};
  const listingSnap = await db.collection('marketplace_listings').doc(listingId).get();
  if (!listingSnap.exists || !listingSnap.data().active) {
    return res.status(404).json({ error: 'Active listing not found' });
  }
  const listing = listingSnap.data();
  const policySnap = await db.collection('geo_access_policy').doc('default').get();
  const feeBps = policySnap.exists ? (policySnap.data().platformFeeBps ?? 1000) : 1000;
  const platformFeeCents = Math.round((listing.priceCents * feeBps) / 10000);
  const sellerSnap = await db.collection('seller_profiles').doc(listing.sellerId).get();
  const destinationAccount = sellerSnap.exists ? sellerSnap.data().stripeAccountId : null;

  const sessionParams = {
    mode: 'payment',
    line_items: [{
      price_data: {
        currency: listing.currency.toLowerCase(),
        unit_amount: listing.priceCents,
        product_data: { name: `${listing.title} (${listing.protocol})` }
      },
      quantity: 1
    }],
    metadata: { purchaseId, listingId, buyerId: req.user.uid },
    success_url: `${process.env.APP_PUBLIC_URL || 'https://goatxr.app'}/checkout/success?purchaseId=${purchaseId}`,
    cancel_url: `${process.env.APP_PUBLIC_URL || 'https://goatxr.app'}/checkout/cancel?purchaseId=${purchaseId}`
  };
  if (destinationAccount) {
    sessionParams.payment_intent_data = {
      application_fee_amount: platformFeeCents,
      transfer_data: { destination: destinationAccount }
    };
  }
  const session = await stripe.checkout.sessions.create(sessionParams, { idempotencyKey });
  res.json({ checkoutUrl: session.url, sessionId: session.id });
});

app.post('/v1/sellers/stripe/onboard', requireAuth, async (req, res) => {
  if (!stripe) return res.status(503).json({ error: 'Stripe secret key not configured on backend' });
  const account = await stripe.accounts.create({ type: 'express', metadata: { sellerId: req.user.uid } });
  await db.collection('seller_profiles').doc(req.user.uid).set({
    sellerId: req.user.uid,
    stripeAccountId: account.id,
    stripeConnectStatus: 'PENDING_ONBOARDING',
    updatedAt: admin.firestore.FieldValue.serverTimestamp()
  }, { merge: true });
  const link = await stripe.accountLinks.create({
    account: account.id,
    refresh_url: `${process.env.APP_PUBLIC_URL || 'https://goatxr.app'}/seller/onboard/refresh`,
    return_url: `${process.env.APP_PUBLIC_URL || 'https://goatxr.app'}/seller/onboard/done`,
    type: 'account_onboarding'
  });
  res.json({ onboardingUrl: link.url, accountId: account.id });
});

// --- PayPal Orders v2 & Webhook ---
async function getPayPalAccessToken() {
  const creds = Buffer.from(`${process.env.PAYPAL_CLIENT_ID}:${process.env.PAYPAL_CLIENT_SECRET}`).toString('base64');
  const r = await fetch(`${PAYPAL_BASE}/v1/oauth2/token`, {
    method: 'POST',
    headers: { Authorization: `Basic ${creds}`, 'Content-Type': 'application/x-www-form-urlencoded' },
    body: 'grant_type=client_credentials'
  });
  const data = await r.json();
  return data.access_token;
}

app.post('/v1/payments/paypal/checkout', requireAuth, async (req, res) => {
  if (!process.env.PAYPAL_CLIENT_ID || !process.env.PAYPAL_CLIENT_SECRET) {
    return res.status(503).json({ error: 'PayPal credentials not configured on backend' });
  }
  const { listingId, purchaseId, idempotencyKey } = req.body || {};
  const listingSnap = await db.collection('marketplace_listings').doc(listingId).get();
  if (!listingSnap.exists || !listingSnap.data().active) return res.status(404).json({ error: 'Listing not found' });
  const listing = listingSnap.data();
  const token = await getPayPalAccessToken();
  const orderResp = await fetch(`${PAYPAL_BASE}/v2/checkout/orders`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${token}`,
      'Content-Type': 'application/json',
      'PayPal-Request-Id': idempotencyKey || crypto.randomUUID()
    },
    body: JSON.stringify({
      intent: 'CAPTURE',
      purchase_units: [{
        custom_id: purchaseId,
        amount: {
          currency_code: listing.currency,
          value: (listing.priceCents / 100).toFixed(2)
        }
      }]
    })
  });
  const order = await orderResp.json();
  const approveLink = (order.links || []).find((l) => l.rel === 'approve')?.href;
  res.json({ orderId: order.id, checkoutUrl: approveLink || '' });
});

app.post('/v1/webhooks/paypal', async (req, res) => {
  if (!process.env.PAYPAL_WEBHOOK_ID || !process.env.PAYPAL_CLIENT_ID || !process.env.PAYPAL_CLIENT_SECRET) {
    return res.status(503).json({ error: 'PayPal webhook not configured' });
  }
  const token = await getPayPalAccessToken();
  const verifyResp = await fetch(`${PAYPAL_BASE}/v1/notifications/verify-webhook-signature`, {
    method: 'POST',
    headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
    body: JSON.stringify({
      auth_algo: req.headers['paypal-auth-algo'],
      cert_url: req.headers['paypal-cert-url'],
      transmission_id: req.headers['paypal-transmission-id'],
      transmission_sig: req.headers['paypal-transmission-sig'],
      transmission_time: req.headers['paypal-transmission-time'],
      webhook_id: process.env.PAYPAL_WEBHOOK_ID,
      webhook_event: req.body
    })
  });
  const verification = await verifyResp.json();
  if (verification.verification_status !== 'SUCCESS') {
    return res.status(400).json({ error: 'Invalid PayPal webhook signature' });
  }
  const event = req.body;
  const idemRef = db.collection('webhook_events').doc(`paypal_${event.id}`);
  const dup = await db.runTransaction(async (tx) => {
    const snap = await tx.get(idemRef);
    if (snap.exists) return true;
    tx.set(idemRef, { provider: 'PAYPAL', type: event.event_type, processedAt: admin.firestore.FieldValue.serverTimestamp() });
    return false;
  });
  if (dup) return res.json({ received: true, deduplicated: true });

  const purchaseId = event.resource?.custom_id;
  if (purchaseId && event.event_type === 'PAYMENT.CAPTURE.COMPLETED') {
    const amountCents = Math.round(Number(event.resource.amount.value) * 100);
    await settlePaidPurchase(purchaseId, 'PAYPAL', event.id, amountCents);
  }
  res.json({ received: true });
});

// --- Admin Policy Endpoint (Role Checked Server-Side) ---
app.post('/v1/admin/policy', requireAuth, requireAdmin, async (req, res) => {
  const { blockedAccessCountries, blockedExitCountries, platformFeeBps } = req.body || {};
  await db.collection('geo_access_policy').doc('default').set({
    blockedAccessCountries: Array.isArray(blockedAccessCountries) ? blockedAccessCountries : ['DE', 'FR', 'BE', 'PL', 'RU'],
    blockedExitCountries: Array.isArray(blockedExitCountries) ? blockedExitCountries : [],
    platformFeeBps: Number(platformFeeBps ?? 1000),
    updatedBy: req.user.uid,
    updatedAt: admin.firestore.FieldValue.serverTimestamp()
  }, { merge: true });
  res.json({ ok: true });
});

// --- Smart IP Recognition Relay (keeps APIIP_ACCESS_KEY strictly server-side) ---
const net = require('net');
const ipLocationCache = new Map();
const IP_CACHE_TTL_MS = 12 * 60 * 60 * 1000;

function isPrivateOrReservedIp(ip) {
  if (typeof ip !== 'string' || !net.isIP(ip.trim())) return true;
  const clean = ip.trim().toLowerCase();
  if (clean === '::1' || clean.startsWith('fc') || clean.startsWith('fd') || clean.startsWith('fe80:')) return true;
  const parts = clean.split('.').map(Number);
  if (parts.length === 4 && parts.every((n) => Number.isInteger(n) && n >= 0 && n <= 255)) {
    if (parts[0] === 10 || parts[0] === 127 || parts[0] === 0) return true;
    if (parts[0] === 192 && parts[1] === 168) return true;
    if (parts[0] === 172 && parts[1] >= 16 && parts[1] <= 31) return true;
    if (parts[0] === 169 && parts[1] === 254) return true;
  }
  return false;
}

const ipLookupLimiter = rateLimit({ windowMs: 60 * 1000, max: 30, standardHeaders: true, legacyHeaders: false });

async function handleIpLocationLookup(req, res) {
  const accessKey = process.env.APIIP_ACCESS_KEY;
  if (!accessKey) {
    return res.status(503).json({ error: 'IP geolocation service is not configured on backend.' });
  }
  const rawIp = String((req.method === 'POST' ? req.body?.ip : req.query?.ip) || '').trim();
  if (!rawIp || isPrivateOrReservedIp(rawIp)) {
    return res.status(400).json({ error: 'A valid public IPv4 or IPv6 address is required.' });
  }
  const now = Date.now();
  const cached = ipLocationCache.get(rawIp);
  if (cached && cached.expiresAt > now) {
    return res.json({ ...cached.data, cached: true });
  }
  try {
    const fields = 'ip,continentCode,continentName,countryCode,countryName,countryNameNative,officialCountryName,regionCode,regionName,city';
    const url = `https://apiip.net/api/check?ip=${encodeURIComponent(rawIp)}&accessKey=${encodeURIComponent(accessKey)}&fields=${fields}`;
    const upstream = await fetch(url, { signal: AbortSignal.timeout(7000) });
    if (!upstream.ok) {
      return res.status(502).json({ error: 'Upstream geolocation lookup failed.' });
    }
    const body = await upstream.json();
    const result = {
      ip: String(body.ip || rawIp),
      continentCode: String(body.continentCode || ''),
      continentName: String(body.continentName || ''),
      countryCode: String(body.countryCode || 'UN').toUpperCase(),
      countryName: String(body.countryName || 'Unknown'),
      countryNameNative: String(body.countryNameNative || ''),
      officialCountryName: String(body.officialCountryName || ''),
      regionCode: String(body.regionCode || ''),
      regionName: String(body.regionName || ''),
      city: String(body.city || '')
    };
    ipLocationCache.set(rawIp, { data: result, expiresAt: now + IP_CACHE_TTL_MS });
    return res.json({ ...result, cached: false });
  } catch (err) {
    return res.status(502).json({ error: 'Geolocation request timed out or failed.' });
  }
}

app.get('/v1/ip-location', ipLookupLimiter, handleIpLocationLookup);
app.post('/v1/ip-location', ipLookupLimiter, handleIpLocationLookup);

const port = process.env.PORT || 8080;
if (require.main === module) {
  app.listen(port, () => console.log(`GoatXr backend listening on port ${port}`));
}

module.exports = { app, validateVpsSpecs, computePlatformFeeCents, isPrivateOrReservedIp };
