# Jagiellońskie — Domowe zarządzanie (Zakupy i Przepisy)

Aplikacja Kotlin Multiplatform (**Android + WebAssembly**) dla 2-osobowego gospodarstwa domowego z aktualizacjami w czasie rzeczywistym (**Supabase Realtime**) oraz trwałym cache offline (**Store5 `5.1.0-beta01`**). Interfejs w języku polskim.

## Funkcjonalności

- **Logowanie (2 prywatne konta)**: bezhasłowe logowanie przez Magic Link (deep link `jagiellonskie://login-callback` na Androidzie) oraz 6-cyfrowy kod OTP z tego samego e-maila (dla iOS PWA), wyłączona publiczna rejestracja (`enable_signup = false`), RLS ograniczony do zalogowanych użytkowników.
- **Lista zakupów (Realtime + Offline)**: szybkie dodawanie produktów z opcjonalną ilością, jednostką i kategorią, odhaczanie z sekcją *Kupione*, grupowanie/filtrowanie po kategoriach, przycisk *Wyczyść kupione* i synchronizacja na żywo między urządzeniami.
- **Przepisy z linkami i składnikami**: zapisywanie przepisów z linkiem do YouTube lub strony www (otwieranie jednym kliknięciem), notatkami i ustrukturyzowanymi składnikami (ilość, jednostka, kategoria) oraz szybkim dodawaniem wybranych składników bezpośrednio do listy zakupów.
- **Gotowość pod PWA**: trwały cache w `localStorage`, przywracanie sesji offline, odświeżanie przy zdarzeniach `visibilitychange` / `online` oraz adaptacyjny układ (`NavigationBar` / `NavigationRail`).

## Architektura modułów

- [`core/domain`](./core/domain) — czyste modele domenowe, polskie kategorie, interfejsy repozytoriów, przypadki użycia (`AddRecipeIngredientsToShoppingListUseCase`, `RecipeUrlParser`, `QuantityFormatter`). Zero zależności od Compose, Supabase i Store5.
- [`core/data`](./core/data) — konfiguracja Supabase (`Auth`, `Postgrest`, `Realtime`), DTO + mappery, `Store5 MutableStore`, trwały `SourceOfTruth` i `Bookkeeper` (pliki JSON na Androidzie / `localStorage` w WasmJs), `ShoppingRealtimeSync`, `RecipeRealtimeSync`, implementacje repozytoriów.
- [`core/ui`](./core/ui) — motyw Material 3, lekkie wektorowe ikony (`AppIcons`), wspólne komponenty UI (`SyncStatusBadge`, `CategorySelectorRow`, `EmptyStatePanel`).
- [`feature/auth`](./feature/auth) — ekran i logika logowania.
- [`feature/shopping`](./feature/shopping) — ekran listy zakupów i `ShoppingListViewModel`.
- [`feature/recipes`](./feature/recipes) — lista, szczegóły, edytor przepisów oraz dialog dodawania składników do listy zakupów.
- [`shared`](./shared) — Composition Root z **Metro `1.6.1`** (`@DependencyGraph(AppScope::class)` w `AppGraph`, konfiguracja w [`templates/metro.module-template.yaml`](./templates/metro.module-template.yaml)), bramka logowania, adaptacyjna nawigacja, hooki cyklu życia (`AppResumeEffect`).
- [`androidApp`](./androidApp) i [`webApp`](./webApp) — cienkie punkty startowe dla Androida i WebAssembly.

## Konfiguracja Supabase

1. Zastosuj migrację z [`supabase/migrations/20261216114700_create_home_management_tables.sql`](./supabase/migrations/20261216114700_create_home_management_tables.sql):
   ```bash
   supabase db push
   ```
2. W panelu Supabase (**Authentication → Providers / Settings**):
   - Wyłącz opcję **Allow new users to sign up** (`enable_signup = false`).
   - Utwórz ręcznie 2 konta użytkowników w **Authentication → Users**.
3. W panelu Supabase (**Authentication → URL Configuration**):
   - Ustaw **Site URL** na adres produkcyjny PWA (np. `https://<user>.github.io/<repo>/`).
   - Dodaj do **Redirect URLs**:
     - `jagiellonskie://login-callback` (deep link dla aplikacji Android)
     - adres produkcyjny PWA (np. `https://<user>.github.io/<repo>/`)
     - lokalny adres deweloperski (np. `http://localhost:8080/`)
4. W panelu Supabase (**Authentication → Email Templates → Magic Link**):
   - Umieść w szablonie zarówno link logowania (`{{ .ConfirmationURL }}`), jak i 6-cyfrowy kod (`{{ .Token }}`), aby Android mógł otwierać aplikację jednym kliknięciem, a iOS PWA logować się kodem bez przechodzenia do Safari:
     ```html
     <h2>Logowanie do Jagiellońskie</h2>
     <p>Twój 6-cyfrowy kod logowania (do wpisania w iPhone PWA):</p>
     <p style="font-size: 24px; font-weight: bold; letter-spacing: 4px;">{{ .Token }}</p>
     <p>Lub kliknij link (Android / przeglądarka):</p>
     <p><a href="{{ .ConfirmationURL }}">Zaloguj się do aplikacji</a></p>
     ```

## Budowanie, uruchamianie i testy

- Budowanie wszystkich modułów (Android + Web): `./kotlin build`
- Testy jednostkowe (bez wywołań prawdziwego API, na Android JVM i WasmJs): `./kotlin test`
- Uruchomienie Androida: `./kotlin run -m androidApp`
- Uruchomienie Web (dev): `./kotlin run -m webApp`
- Budowanie wersji produkcyjnej PWA (WasmJs Release + Workbox Service Worker → `build/pwa/`): `./build-pwa.sh`
