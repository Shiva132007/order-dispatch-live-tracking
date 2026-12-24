import { useState, type FormEvent } from 'react'
import {
  api,
  type AccountRole,
  type AuthSession,
} from './api'
import './Auth.css'

const roles: {
  value: AccountRole
  title: string
  caption: string
  icon: string
}[] = [
  {
    value: 'CUSTOMER',
    title: 'Customer',
    caption: 'Order and follow deliveries',
    icon: '01',
  },
  {
    value: 'RIDER',
    title: 'Delivery person',
    caption: 'Accept and complete deliveries',
    icon: '02',
  },
  {
    value: 'RESTAURANT',
    title: 'Food shop owner',
    caption: 'Manage incoming food orders',
    icon: '03',
  },
]

interface AuthPageProps {
  onAuthenticated: (session: AuthSession) => void
  onOpenDemo: () => void
}

export default function AuthPage({
  onAuthenticated,
  onOpenDemo,
}: AuthPageProps) {
  const [role, setRole] = useState<AccountRole>('CUSTOMER')
  const [registering, setRegistering] = useState(true)
  const [displayName, setDisplayName] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [latitude, setLatitude] = useState('')
  const [longitude, setLongitude] = useState('')
  const [locationBusy, setLocationBusy] = useState(false)
  const [locationMessage, setLocationMessage] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  const selectedRole = roles.find((item) => item.value === role) ?? roles[0]

  function useCurrentLocation() {
    setLocationMessage('')
    if (!navigator.geolocation) {
      setLocationMessage('This browser does not provide device location. Enter coordinates below.')
      return
    }

    setLocationBusy(true)
    navigator.geolocation.getCurrentPosition(
      ({ coords }) => {
        setLatitude(coords.latitude.toFixed(6))
        setLongitude(coords.longitude.toFixed(6))
        setLocationMessage('Using this device’s current location. You can edit it below.')
        setLocationBusy(false)
      },
      (reason) => {
        const message = reason.code === reason.PERMISSION_DENIED
          ? 'Location permission was denied. Allow location for this site in your browser settings, or enter coordinates below.'
          : reason.code === reason.POSITION_UNAVAILABLE
            ? 'Your current location is unavailable. Enter coordinates below.'
            : 'Location request timed out. Try again or enter coordinates below.'
        setLocationMessage(message)
        setLocationBusy(false)
      },
      { enableHighAccuracy: true, timeout: 12000, maximumAge: 30000 },
    )
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setBusy(true)
    setError('')
    try {
      const session = registering
        ? await api.registerAccount({
            displayName: displayName.trim(),
            email: email.trim(),
            password,
            role,
            latitude: Number(latitude),
            longitude: Number(longitude),
          })
        : await api.loginAccount({ email: email.trim(), password, role })
      onAuthenticated(session)
    } catch (reason) {
      setError(
        reason instanceof Error
          ? reason.message
          : 'We could not sign you in. Please try again.',
      )
    } finally {
      setBusy(false)
    }
  }

  return (
    <main className="auth-shell">
      <header className="auth-topbar">
        <a className="brand" href="/" aria-label="Tomato Live home">
          <span className="brand-mark" aria-hidden="true">T</span>
          <span>tomato<span className="brand-light">live</span></span>
        </a>
        <span className="auth-topbar-note">ORDER DISPATCH · LIVE TRACKING</span>
      </header>

      <div className="auth-layout">
        <section className={`auth-story auth-story-${role.toLowerCase()}`}>
          <p className="eyebrow">ONE DELIVERY, EVERY ROLE</p>
          <h1>
            Good food,
            <br />
            moving together.
          </h1>
          <p className="auth-story-copy">
            Sign in as a customer, delivery person, or food shop owner. Each
            account opens the tools for that part of the delivery.
          </p>
          <div className="auth-story-note">
            <span className="auth-story-spark" aria-hidden="true">✳</span>
            <span>
              <strong>{selectedRole.title}</strong>
              <br />
              {selectedRole.caption}
            </span>
          </div>
          <div className="auth-story-footer">
            <span>01 — ORDER</span>
            <span>02 — PREPARE</span>
            <span>03 — DELIVER</span>
          </div>
        </section>

        <section className="auth-panel">
          <div className="auth-panel-heading">
            <p className="eyebrow">{registering ? 'GET STARTED' : 'WELCOME BACK'}</p>
            <h2>{registering ? 'Create your account' : 'Sign in'}</h2>
            <p>
              {registering
                ? 'Choose your role to set up the right account.'
                : `Sign in to your ${selectedRole.title.toLowerCase()} account.`}
            </p>
          </div>

          <div className="role-choices" aria-label="Choose your account type">
            {roles.map((item) => (
              <button
                className={`role-choice ${role === item.value ? 'selected' : ''}`}
                key={item.value}
                type="button"
                aria-pressed={role === item.value}
                onClick={() => setRole(item.value)}
              >
                <span className="role-choice-icon">{item.icon}</span>
                <span>
                  <strong>{item.title}</strong>
                  <small>{item.caption}</small>
                </span>
                <span className="role-choice-check" aria-hidden="true">
                  {role === item.value ? '✓' : ''}
                </span>
              </button>
            ))}
          </div>

          <form className="auth-form" onSubmit={(event) => void submit(event)}>
            {registering && (
              <label className="auth-field">
                <span>{role === 'RESTAURANT' ? 'Food shop name' : 'Your name'}</span>
                <input
                  autoComplete="name"
                  maxLength={120}
                  required
                  value={displayName}
                  onChange={(event) => setDisplayName(event.target.value)}
                  placeholder={
                    role === 'RESTAURANT' ? 'e.g. Tomato Kitchen' : 'e.g. Alex'
                  }
                />
              </label>
            )}
            <label className="auth-field">
              <span>Email address</span>
              <input
                autoComplete="email"
                maxLength={320}
                required
                type="email"
                value={email}
                onChange={(event) => setEmail(event.target.value)}
                placeholder="you@example.com"
              />
            </label>
            <label className="auth-field">
              <span>Password</span>
              <input
                autoComplete={registering ? 'new-password' : 'current-password'}
                minLength={registering ? 8 : undefined}
                maxLength={64}
                required
                type="password"
                value={password}
                onChange={(event) => setPassword(event.target.value)}
                placeholder={registering ? 'At least 8 characters' : 'Your password'}
              />
            </label>

            {registering && (
              <div className="auth-location">
                <p>
                  {role === 'CUSTOMER'
                    ? 'Customer delivery location'
                    : role === 'RESTAURANT'
                      ? 'Food shop location'
                      : 'Starting rider location'}
                </p>
                <button
                  className="auth-location-button"
                  type="button"
                  disabled={locationBusy}
                  onClick={useCurrentLocation}
                >
                  {locationBusy ? 'Getting current location…' : 'Use my current location'}
                </button>
                {locationMessage && (
                  <small className="auth-location-message" role="status">
                    {locationMessage}
                  </small>
                )}
                <div>
                  <label className="auth-field">
                    <span>Latitude</span>
                    <input
                      inputMode="decimal"
                      max="90"
                      min="-90"
                      required
                      step="any"
                      type="number"
                      value={latitude}
                      onChange={(event) => setLatitude(event.target.value)}
                    />
                  </label>
                  <label className="auth-field">
                    <span>Longitude</span>
                    <input
                      inputMode="decimal"
                      max="180"
                      min="-180"
                      required
                      step="any"
                      type="number"
                      value={longitude}
                      onChange={(event) => setLongitude(event.target.value)}
                    />
                  </label>
                </div>
                <small>
                  Allow location access to fill this with your device’s position, or enter it manually.
                </small>
              </div>
            )}

            {error && <p className="auth-error" role="alert">{error}</p>}
            <button className="auth-submit" disabled={busy} type="submit">
              {busy
                ? 'Please wait…'
                : registering
                  ? `Create ${selectedRole.title.toLowerCase()} account`
                  : `Sign in as ${selectedRole.title.toLowerCase()}`}
              {!busy && <span aria-hidden="true">→</span>}
            </button>
          </form>

          <div className="auth-switch">
            {registering ? 'Already have an account?' : 'New to Tomato Live?'}
            <button
              type="button"
              onClick={() => {
                setRegistering(!registering)
                setError('')
              }}
            >
              {registering ? 'Sign in' : 'Create account'}
            </button>
          </div>
          <button className="auth-demo-link" onClick={onOpenDemo} type="button">
            Open the original shared-device demo
          </button>
        </section>
      </div>

      <footer className="auth-footer">
        <span>Tomato Live · learning demo</span>
        <span>Account passwords are securely hashed on the backend.</span>
      </footer>
    </main>
  )
}
