# PWA First Release Checklist

## Supabase Auth Configuration (GitHub Pages + Magic Link / OTP)

- [x] Paste the GitHub Pages URL (`https://kezc.github.io/jagiellonskie/`) into **Supabase Dashboard → Authentication → URL Configuration** (**Site URL** and **Redirect URLs**) — pushed via `supabase config push`.
- [x] Add `jagiellonskie://login-callback` to **Redirect URLs** for the Android app deep link — pushed via `supabase config push`.
- [ ] Update **Supabase Dashboard → Authentication → Email Templates → Magic Link** to include both `{{ .Token }}` (6-digit code for iOS PWA) and `{{ .ConfirmationURL }}` (magic link for Android / browser). Ready-to-use template is in [`supabase/templates/magic_link.html`](./supabase/templates/magic_link.html). *(Note: Supabase Free tier requires configuring a custom SMTP provider first at **Authentication → SMTP** before email templates can be modified.)*

> **Note:** We don't need the GitHub Pages URL in the app code ahead of time. On Web/PWA we derive `redirectUrl` dynamically from `window.location.origin + window.location.pathname`, so the code works identically on `localhost` and GitHub Pages (including subpath hosting like `https://<user>.github.io/<repo>/`). You'll only need to paste the GitHub Pages URL into the Supabase Dashboard when you deploy.
