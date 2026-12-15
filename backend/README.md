# GoatXr Marketplace & Geo Policy Companion Backend

This Node.js service powers live Stripe Connect, PayPal Marketplace payments, webhook verification, authoritative GeoIP policy checks, and server-side Admin moderation.

## Required Environment Variables
- `FIRESTORE_DATABASE_ID`: `ai-studio-android-goatxr-cc0f4d3c-0a31-494d-bc21-0bb89bfce7be`
- `STRIPE_SECRET_KEY`: Stripe test/live secret key (never put in Android app)
- `STRIPE_WEBHOOK_SECRET`: Stripe signing secret (`whsec_...`)
- `PAYPAL_MODE`: `sandbox` or `live`
- `PAYPAL_CLIENT_ID`, `PAYPAL_CLIENT_SECRET`, `PAYPAL_WEBHOOK_ID`
- `APP_PUBLIC_URL`: Public HTTPS callback URL

## Connect Android App
Set `GOATXR_BACKEND_URL=https://your-backend-host` in AI Studio Secrets / `.env`. Until configured, paid Stripe/PayPal checkouts stay explicitly disabled while Free ($0) Marketplace profiles and Firestore Geo Policy work directly.
