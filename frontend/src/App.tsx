import { useEffect, useState } from 'react'
import {
  api,
  type AccountRole,
  type AuthSession,
  type DemoActors,
  type Order,
  type OrderStatus,
  type RiderOffer,
  type SharedDemo,
  type TrackingSnapshot,
} from './api'
import AuthPage from './AuthPage'
import RoleDashboard from './RoleDashboard'
import './App.css'

type LinkState = 'checking' | 'online' | 'offline'
type StreamState = 'idle' | 'connecting' | 'live' | 'closed' | 'error'

const milestones = [
  'Order placed',
  'Payment confirmed',
  'Restaurant ready',
  'Rider assigned',
  'Picked up',
  'Delivered',
]

function milestoneIndex(status: OrderStatus | undefined, riderAccepted: boolean) {
  if (!status) return -1
  if (status === 'PLACED') return 0
  if (status === 'ACCEPTED') return 1
  if (status === 'READY') return riderAccepted ? 3 : 2
  if (status === 'PICKED_UP') return 4
  if (status === 'DELIVERED') return 5
  return -1
}

function formatTime(value: string) {
  return new Intl.DateTimeFormat(undefined, {
    hour: 'numeric',
    minute: '2-digit',
    second: '2-digit',
  }).format(new Date(value))
}

function readSharedDemo(): SharedDemo | null {
  const fragment = window.location.hash
  let encoded = fragment.startsWith('#demo=') ? fragment.slice(6) : ''
  if (!encoded) {
    encoded = window.sessionStorage.getItem('tomato-live-shared-demo') ?? ''
  }
  if (!encoded) return null

  try {
    const binary = window.atob(encoded.replace(/-/g, '+').replace(/_/g, '/'))
    const bytes = Uint8Array.from(binary, (character) => character.charCodeAt(0))
    const value = JSON.parse(new TextDecoder().decode(bytes)) as Partial<SharedDemo> & {
      version?: number
    }
    if (
      value.version !== 1 ||
      typeof value.orderId !== 'string' ||
      typeof value.latitude !== 'string' ||
      typeof value.longitude !== 'string' ||
      !value.customer ||
      !value.rider ||
      typeof value.customer.id !== 'string' ||
      typeof value.customer.token !== 'string' ||
      typeof value.rider.id !== 'string' ||
      typeof value.rider.token !== 'string'
    ) {
      return null
    }

    window.sessionStorage.setItem('tomato-live-shared-demo', encoded)
    if (fragment.startsWith('#demo=')) {
      window.history.replaceState(
        null,
        '',
        `${window.location.pathname}${window.location.search}`,
      )
    }
    return value as SharedDemo
  } catch {
    window.sessionStorage.removeItem('tomato-live-shared-demo')
    return null
  }
}

function DemoApp() {
  const [sharedDemo] = useState(readSharedDemo)
  const [riderMode, setRiderMode] = useState(Boolean(sharedDemo))
  const [shareCreated, setShareCreated] = useState(false)
  const [shareUrl, setShareUrl] = useState('')
  const [demoAccessKey, setDemoAccessKey] = useState(
    () => window.sessionStorage.getItem('tomato-live-access-key') ?? '',
  )
  const [backendLink, setBackendLink] = useState<LinkState>('checking')
  const [actors, setActors] = useState<DemoActors | null>(() =>
    sharedDemo
      ? {
          riders: [sharedDemo.rider],
          customers: [sharedDemo.customer],
          restaurants: [],
        }
      : null,
  )
  const [order, setOrder] = useState<Order | null>(null)
  const [offers, setOffers] = useState<RiderOffer[]>([])
  const [tracking, setTracking] = useState<TrackingSnapshot | null>(null)
  const [streamState, setStreamState] = useState<StreamState>('idle')
  const [riderAccepted, setRiderAccepted] = useState(false)
  const [lastPing, setLastPing] = useState<string | null>(null)
  const [amount, setAmount] = useState('24.00')
  const [latitude, setLatitude] = useState('37.7749')
  const [longitude, setLongitude] = useState('-122.4194')
  const [busyAction, setBusyAction] = useState<string | null>(null)
  const [notice, setNotice] = useState('')
  const [error, setError] = useState('')
  const [activity, setActivity] = useState<string[]>([])

  const currentMilestone = milestoneIndex(order?.status, riderAccepted)
  const activeOrderId = order?.id
  const activeOrderStatus = order?.status
  const currentTracking =
    tracking?.order_id === activeOrderId ? tracking : null
  const activeOffer =
    activeOrderStatus === 'READY' && !riderAccepted
      ? offers.find((offer) => offer.order_id === activeOrderId)
      : undefined
  const terminalOrder =
    order?.status === 'DELIVERED' || order?.status === 'CANCELLED'

  useEffect(() => {
    if (!sharedDemo) return
    let active = true
    void api
      .getOrder(sharedDemo.customer.token, sharedDemo.orderId)
      .then((currentOrder) => {
        if (active) {
          setOrder(currentOrder)
          setNotice('Joined the shared delivery as the rider.')
          addActivity(`Joined order ${currentOrder.id.slice(0, 8)}`)
        }
      })
      .catch((reason: unknown) => {
        if (active) setError(errorMessage(reason))
      })
    return () => {
      active = false
    }
  }, [sharedDemo])

  useEffect(() => {
    let active = true
    const check = async () => {
      try {
        await api.checkHealth()
        if (active) setBackendLink('online')
      } catch {
        if (active) setBackendLink('offline')
      }
    }

    void check()
    const timer = window.setInterval(() => void check(), 10000)
    return () => {
      active = false
      window.clearInterval(timer)
    }
  }, [])

  useEffect(() => {
    if (!actors || !riderMode || terminalOrder) return

    let active = true
    const rider = actors.riders[0]
    const ping = async () => {
      try {
        await api.updateRiderLocation(
          rider.id,
          rider.token,
          Number(latitude),
          Number(longitude),
        )
        if (active) setLastPing(new Date().toISOString())
      } catch (reason) {
        if (active) setError(errorMessage(reason))
      }
    }

    void ping()
    const timer = window.setInterval(() => void ping(), 15000)
    return () => {
      active = false
      window.clearInterval(timer)
    }
  }, [actors, latitude, longitude, riderMode, terminalOrder])

  useEffect(() => {
    if (
      !actors ||
      !riderMode ||
      !activeOrderId ||
      activeOrderStatus !== 'READY' ||
      riderAccepted
    ) {
      return
    }

    let active = true
    let requestInFlight = false
    const rider = actors.riders[0]
    const poll = async () => {
      if (requestInFlight) return
      requestInFlight = true
      try {
        const result = await api.getRiderOffers(rider.id, rider.token)
        if (active) {
          setOffers(
            result.offers.filter((offer) => offer.order_id === activeOrderId),
          )
        }
      } catch (reason) {
        if (active) setError(errorMessage(reason))
      } finally {
        requestInFlight = false
      }
    }

    void poll()
    const timer = window.setInterval(() => void poll(), 2000)
    return () => {
      active = false
      window.clearInterval(timer)
    }
  }, [actors, activeOrderId, activeOrderStatus, riderAccepted, riderMode])

  useEffect(() => {
    if (!actors || !activeOrderId) return

    const controller = new AbortController()
    const customer = actors.customers[0]
    void api
      .subscribeToTracking(
        activeOrderId,
        customer.token,
        controller.signal,
        (snapshot) => {
          setTracking(snapshot)
          setOrder((currentOrder) =>
            currentOrder?.id === snapshot.order_id
              ? { ...currentOrder, status: snapshot.status }
              : currentOrder,
          )
          if (snapshot.rider_location?.rider_id === actors.riders[0].id) {
            setRiderAccepted(true)
          }
        },
        () => setStreamState('live'),
      )
      .then(() => setStreamState('closed'))
      .catch((reason: unknown) => {
        if (!controller.signal.aborted) {
          setStreamState('error')
          setError(errorMessage(reason))
        }
      })

    return () => controller.abort()
  }, [actors, activeOrderId])

  function addActivity(message: string) {
    const time = new Intl.DateTimeFormat(undefined, {
      hour: 'numeric',
      minute: '2-digit',
    }).format(new Date())
    setActivity((items) => [`${time} · ${message}`, ...items].slice(0, 6))
  }

  async function runAction(action: () => Promise<void>) {
    if (busyAction !== null) return
    setBusyAction('pending')
    setError('')
    setNotice('')
    try {
      await action()
    } catch (reason) {
      const message = errorMessage(reason)
      setError(message)
      addActivity(`Action failed: ${message}`)
    } finally {
      setBusyAction(null)
    }
  }

  async function startDemo() {
    const near = { lat: Number(latitude), lng: Number(longitude) }
    if (!Number.isFinite(near.lat) || !Number.isFinite(near.lng)) {
      throw new Error('Enter valid latitude and longitude coordinates.')
    }

    const createdActors = await api.createDemoActors(near, demoAccessKey.trim())
    if (demoAccessKey.trim()) {
      window.sessionStorage.setItem('tomato-live-access-key', demoAccessKey.trim())
    }
    setActors(createdActors)
    setOrder(null)
    setOffers([])
    setTracking(null)
    setStreamState('idle')
    setRiderAccepted(false)
    setLastPing(null)
    setActivity([])
    addActivity('Created a customer, restaurant, and rider')
    setNotice('Demo actors are ready. The rider location will ping automatically.')
  }

  async function placeOrder() {
    if (!actors) return
    if (!Number.isFinite(Number(amount)) || Number(amount) <= 0) {
      throw new Error('Enter an order total greater than zero.')
    }

    const createdOrder = await api.createOrder(
      actors.customers[0].token,
      actors.restaurants[0].id,
      amount,
    )
    setOrder(createdOrder)
    setTracking(null)
    setStreamState('connecting')
    setRiderAccepted(false)
    addActivity(`Order ${createdOrder.id.slice(0, 8)} placed`)
    setNotice('Order placed. Simulate payment to unlock restaurant preparation.')
  }

  async function confirmDemoPayment() {
    if (!order || !actors) return
    await api.simulatePayment(order.id, demoAccessKey.trim())
    const updatedOrder = await api.getOrder(actors.customers[0].token, order.id)
    setOrder(updatedOrder)
    addActivity('Demo payment confirmed; order accepted')
    setNotice('Payment simulated locally. No real payment was taken.')
  }

  async function markReady() {
    if (!order || !actors) return
    const updatedOrder = await api.changeOrderStatus(
      actors.restaurants[0].token,
      order.id,
      'READY',
    )
    setOrder(updatedOrder)
    addActivity('Restaurant marked the order ready')
    setNotice('Dispatch is searching for the online rider.')
  }

  async function acceptOffer(offer: RiderOffer) {
    if (!actors || !order) return
    const rider = actors.riders[0]
    await api.acceptRiderOffer(rider.id, rider.token, offer.offer_id)
    const updatedOrder = await api.getOrder(actors.customers[0].token, order.id)
    setOrder(updatedOrder)
    setRiderAccepted(true)
    setOffers([])
    addActivity('Rider accepted the dispatch offer')
    setNotice('Rider assigned. Continue with pickup and delivery actions.')
  }

  async function updateRiderStatus(status: 'PICKED_UP' | 'DELIVERED') {
    if (!actors || !order) return
    const updatedOrder = await api.changeOrderStatus(
      actors.riders[0].token,
      order.id,
      status,
    )
    setOrder(updatedOrder)
    addActivity(
      status === 'PICKED_UP'
        ? 'Rider picked up the order'
        : 'Rider completed the delivery',
    )
    setNotice(
      status === 'DELIVERED'
        ? 'Delivery complete. The tracking stream will close.'
        : 'Pickup confirmed. Mark delivered when the rider arrives.',
    )
  }

  async function clearDemo() {
    setActors(null)
    setOrder(null)
    setOffers([])
    setTracking(null)
    setStreamState('idle')
    setRiderAccepted(false)
    setLastPing(null)
    setActivity([])
    window.sessionStorage.removeItem('tomato-live-shared-demo')
    window.history.replaceState(
      null,
      '',
      `${window.location.pathname}${window.location.search}`,
    )
    setError('')
    setNotice('Screen cleared. Existing demo records remain in the database.')
  }

  async function shareRiderSession() {
    if (!actors || !order) return
    const payload: SharedDemo & { version: number } = {
      version: 1,
      orderId: order.id,
      customer: actors.customers[0],
      rider: actors.riders[0],
      latitude,
      longitude,
    }
    const bytes = new TextEncoder().encode(JSON.stringify(payload))
    const binary = Array.from(bytes, (byte) => String.fromCharCode(byte)).join('')
    const encoded = window.btoa(binary)
    const url = `${window.location.origin}${window.location.pathname}#demo=${encoded}`

    setShareUrl(url)
    setShareCreated(true)
    setRiderMode(false)
    try {
      await navigator.clipboard.writeText(url)
      setNotice('Rider link copied. Open it on the second device to join this order.')
    } catch {
      setNotice('Copy the rider link below and open it on the second device.')
    }
  }

  function updateAccessKey(value: string) {
    setDemoAccessKey(value)
    window.sessionStorage.setItem('tomato-live-access-key', value)
  }

  return (
    <main className="app-shell">
      <header className="topbar">
        <a className="brand" href="/" aria-label="Tomato Live home">
          <span className="brand-mark" aria-hidden="true">T</span>
          <span>tomato<span className="brand-light">live</span></span>
        </a>
        <div className="topbar-right">
          <span className={`connection-pill ${backendLink}`}>
            <span className="connection-dot" />
            {backendLink === 'online'
              ? 'Backend connected'
              : backendLink === 'checking'
                ? 'Checking backend'
                : 'Backend offline'}
          </span>
          <span className="environment-label">LIVE DEMO</span>
        </div>
      </header>

      <section className="intro">
        <div>
          <p className="eyebrow">ORDER DISPATCH · LIVE TRACKING</p>
          <h1>See the whole delivery journey.</h1>
          <p className="intro-copy">
            Run a real order through the Spring Boot API—from checkout and dispatch
            to rider pickup and live customer tracking.
          </p>
        </div>
        <div className="intro-aside">
          <span className="intro-aside-icon" aria-hidden="true">↗</span>
          <span>One click per role.<br />Every change hits the backend.</span>
        </div>
      </section>

      <section className="progress-card" aria-label="Order progress">
        <div className="progress-heading">
          <div>
            <p className="eyebrow">DELIVERY WORKFLOW</p>
            <h2>{order ? 'Order in progress' : 'Your demo, step by step'}</h2>
          </div>
          {order && (
            <span className={`status-badge status-${order.status.toLowerCase()}`}>
              {order.status.replace('_', ' ')}
            </span>
          )}
        </div>
        <ol className="milestones">
          {milestones.map((milestone, index) => (
            <li
              className={
                index < currentMilestone
                  ? 'complete'
                  : index === currentMilestone
                    ? 'current'
                    : ''
              }
              key={milestone}
            >
              <span className="milestone-number">
                {index < currentMilestone ? '✓' : `0${index + 1}`}
              </span>
              <span>{milestone}</span>
            </li>
          ))}
        </ol>
      </section>

      {error && (
        <div className="alert alert-error" role="alert">
          <strong>Something needs attention</strong>
          <span>{error}</span>
          {error.toLowerCase().includes('not found') && !actors && (
            <span className="alert-hint">
              Start the backend with <code>EVAL_ACTORS_ENABLED=true</code> to enable
              the demo actor and payment tools.
            </span>
          )}
        </div>
      )}
      {notice && (
        <div className="alert alert-success" role="status">
          <span className="success-check" aria-hidden="true">✓</span>
          <span>{notice}</span>
        </div>
      )}

      <div className="dashboard-grid">
        <div className="workflow-column">
          {!sharedDemo && (
          <section className="panel setup-panel">
            <PanelHeading
              number="01"
              title="Create your demo team"
              subtitle="Generate real test identities and signed JWTs. The key stays in this browser session."
            />
            <label className="field access-key-field">
              <span>Render demo access key</span>
              <input
                type="password"
                autoComplete="off"
                value={demoAccessKey}
                onChange={(event) => updateAccessKey(event.target.value)}
                placeholder="Paste the EVAL_ACCESS_KEY from Render"
                aria-label="Render demo access key"
              />
            </label>
            <div className="setup-controls">
              <label className="field">
                <span>Latitude</span>
                <input
                  inputMode="decimal"
                  value={latitude}
                  onChange={(event) => setLatitude(event.target.value)}
                  aria-label="Demo latitude"
                />
              </label>
              <label className="field">
                <span>Longitude</span>
                <input
                  inputMode="decimal"
                  value={longitude}
                  onChange={(event) => setLongitude(event.target.value)}
                  aria-label="Demo longitude"
                />
              </label>
              <button
                className="button button-primary"
                onClick={() => void runAction(startDemo)}
                disabled={
                  backendLink !== 'online' ||
                  busyAction !== null
                }
              >
                {busyAction ? 'Working…' : actors ? 'Start a fresh demo' : 'Create demo actors'}
              </button>
            </div>
            <div className="actor-list">
              {actors ? (
                <>
                  <ActorPill role="Customer" id={actors.customers[0].id} />
                  <ActorPill role="Restaurant" id={actors.restaurants[0].id} />
                  <ActorPill role="Rider" id={actors.riders[0].id} />
                  <span className="actor-note">Rider location pings every 15 sec</span>
                </>
              ) : (
                <p className="muted-copy">
                  Creates one customer, one restaurant, and one rider near the
                  coordinates above. Requires the backend evaluation flag.
                </p>
              )}
            </div>
          </section>
          )}

          {sharedDemo && order && (
            <section className="panel shared-order-panel">
              <PanelHeading
                number="01"
                title="Shared delivery"
                subtitle="This rider session is connected to the same order as device 1."
              />
              <div className="order-summary">
                <div>
                  <span className="summary-label">ACTIVE ORDER</span>
                  <strong className="order-id">{order.id}</strong>
                </div>
                <div className="order-total">
                  <span className="summary-label">TOTAL</span>
                  <strong>${Number(order.total).toFixed(2)}</strong>
                </div>
              </div>
              <p className="hint-copy">
                Order status and customer tracking refresh from the shared backend.
              </p>
            </section>
          )}

          {!sharedDemo && (
          <section className="panel">
            <PanelHeading
              number="02"
              title="Customer checkout"
              subtitle="Create an order as the customer, then simulate payment."
            />
            <div className="action-row">
              <label className="field amount-field">
                <span>Order total (USD)</span>
                <div className="input-prefix">
                  <span>$</span>
                  <input
                    type="number"
                    min="0.01"
                    step="0.01"
                    value={amount}
                    onChange={(event) => setAmount(event.target.value)}
                    aria-label="Order total"
                  />
                </div>
              </label>
              <button
                className="button button-primary"
                onClick={() => void runAction(placeOrder)}
                disabled={!actors || Boolean(order) || busyAction !== null}
              >
                Place order
              </button>
              <button
                className="button button-secondary"
                onClick={() => void runAction(confirmDemoPayment)}
                disabled={order?.status !== 'PLACED' || busyAction !== null}
              >
                Simulate payment
              </button>
            </div>
            {order ? (
              <div className="order-summary">
                <div>
                  <span className="summary-label">ACTIVE ORDER</span>
                  <strong className="order-id">{order.id}</strong>
                </div>
                <div className="order-total">
                  <span className="summary-label">TOTAL</span>
                  <strong>${Number(order.total).toFixed(2)}</strong>
                </div>
              </div>
            ) : (
              <p className="hint-copy">
                Payment is simulated through a local-only endpoint. No real card
                or money is involved.
              </p>
            )}
            {order && (
              <div className="share-controls">
                <button
                  className="button button-secondary"
                  onClick={() => void runAction(shareRiderSession)}
                  disabled={busyAction !== null}
                >
                  {shareCreated ? 'Copy rider link again' : 'Share rider link'}
                </button>
                <span>
                  Opens this same order on device 2. Treat the link as a secret;
                  demo tokens expire after one hour.
                </span>
                {shareUrl && (
                  <input
                    className="share-url-input"
                    readOnly
                    value={shareUrl}
                    onFocus={(event) => event.currentTarget.select()}
                    aria-label="Shareable rider link"
                  />
                )}
              </div>
            )}
          </section>
          )}

          <div className="role-grid">
            {!sharedDemo && (
            <section className="panel role-panel">
              <PanelHeading
                number="03"
                title="Restaurant"
                subtitle="Prepare the paid order."
              />
              <div className="role-action">
                <p className="role-status">
                  {order?.status === 'ACCEPTED'
                    ? 'Payment confirmed · ready to dispatch'
                    : order?.status === 'READY' ||
                        order?.status === 'PICKED_UP' ||
                        order?.status === 'DELIVERED'
                      ? 'Order sent to dispatch'
                      : 'Waiting for a paid order'}
                </p>
                <button
                  className="button button-secondary button-full"
                  onClick={() => void runAction(markReady)}
                  disabled={order?.status !== 'ACCEPTED' || busyAction !== null}
                >
                  Mark order ready
                </button>
              </div>
            </section>
            )}

            {(sharedDemo || !shareCreated) && <section className="panel role-panel">
              <PanelHeading
                number="04"
                title="Rider"
                subtitle="Accept an offer and complete delivery."
              />
              <div className="role-action">
                <p className="role-status">
                  {lastPing
                    ? `Online · pinged ${formatTime(lastPing)}`
                    : 'Location ping starts after team setup'}
                </p>
                {sharedDemo && (
                  <div className="rider-location-controls">
                    <label className="field">
                      <span>Rider latitude</span>
                      <input
                        inputMode="decimal"
                        value={latitude}
                        onChange={(event) => setLatitude(event.target.value)}
                        aria-label="Rider latitude"
                      />
                    </label>
                    <label className="field">
                      <span>Rider longitude</span>
                      <input
                        inputMode="decimal"
                        value={longitude}
                        onChange={(event) => setLongitude(event.target.value)}
                        aria-label="Rider longitude"
                      />
                    </label>
                  </div>
                )}
                {activeOffer && !riderAccepted && (
                  <div className="offer-callout">
                    <span>Dispatch offer received</span>
                    <button
                      className="button button-primary button-full"
                      onClick={() => void runAction(() => acceptOffer(activeOffer))}
                      disabled={busyAction !== null}
                    >
                      Accept delivery offer
                    </button>
                  </div>
                )}
                {order?.status === 'READY' && !activeOffer && !riderAccepted && riderMode && (
                  <p className="hint-copy">Searching nearby riders for an offer…</p>
                )}
                {order?.status === 'READY' && riderAccepted && (
                  <button
                    className="button button-secondary button-full"
                    onClick={() => void runAction(() => updateRiderStatus('PICKED_UP'))}
                    disabled={busyAction !== null}
                  >
                    Mark picked up
                  </button>
                )}
                {order?.status === 'PICKED_UP' && (
                  <button
                    className="button button-primary button-full"
                    onClick={() => void runAction(() => updateRiderStatus('DELIVERED'))}
                    disabled={busyAction !== null}
                  >
                    Complete delivery
                  </button>
                )}
                {order?.status === 'DELIVERED' && (
                  <p className="delivered-note">Delivery completed ✓</p>
                )}
              </div>
            </section>}
            {shareCreated && !sharedDemo && (
              <section className="panel role-panel">
                <PanelHeading
                  number="04"
                  title="Rider on device 2"
                  subtitle="The shared link opens the rider view for this same order."
                />
                <p className="role-status">
                  Rider controls and location pings are paused on this customer
                  device.
                </p>
              </section>
            )}
          </div>

          <section className="panel activity-panel">
            <PanelHeading
              number="LOG"
              title="Recent activity"
              subtitle="Actions confirmed by the API."
            />
            {activity.length > 0 ? (
              <ul className="activity-list">
                {activity.map((item, index) => (
                  <li key={`${item}-${index}`}>
                    <span className="activity-dot" />
                    {item}
                  </li>
                ))}
              </ul>
            ) : (
              <p className="muted-copy">Your demo actions will appear here.</p>
            )}
          </section>
        </div>

        <aside className="tracking-column">
          <section className="panel tracking-panel">
            <div className="tracking-heading">
              <div>
                <p className="eyebrow">CUSTOMER VIEW</p>
                <h2>Live tracking</h2>
              </div>
              <span className={`stream-indicator ${streamState}`}>
                <span />
                {streamLabel(streamState)}
              </span>
            </div>

            {currentTracking ? (
              <>
                <div className="map-preview">
                  <div className="map-grid" />
                  <span className="map-route" />
                  <span className="map-pin restaurant-pin">R</span>
                  <span className="map-pin rider-pin">↗</span>
                  <span className="map-caption">ILLUSTRATIVE ROUTE</span>
                </div>
                <div className="tracking-stats">
                  <div>
                    <span className="summary-label">ORDER STATUS</span>
                    <strong>{currentTracking.status.replace('_', ' ')}</strong>
                  </div>
                  <div>
                    <span className="summary-label">ESTIMATED ETA</span>
                    <strong>
                      {currentTracking.eta_minutes == null
                        ? '—'
                        : currentTracking.eta_minutes === 0
                          ? '<1 min'
                          : `${currentTracking.eta_minutes} min`}
                    </strong>
                  </div>
                </div>
                <div className="location-readout">
                  <span className="location-icon" aria-hidden="true">⌖</span>
                  <div>
                    <strong>
                      {currentTracking.rider_location
                        ? `${currentTracking.rider_location.lat.toFixed(5)}, ${currentTracking.rider_location.lng.toFixed(5)}`
                        : 'Waiting for rider location'}
                    </strong>
                    <span>
                      {currentTracking.rider_location?.online
                        ? `Rider online · updated ${formatTime(currentTracking.rider_location.updated_at)}`
                        : 'Rider location is not available yet'}
                    </span>
                  </div>
                </div>
                <p className="tracking-footnote">
                  Diagram is illustrative. ETA is straight-line, not road routing.
                </p>
              </>
            ) : (
              <div className="tracking-empty">
                <div className="empty-route" aria-hidden="true">
                  <span />
                  <span />
                  <span />
                </div>
                <strong>{order ? 'Connecting to the tracking stream…' : 'Your map starts here'}</strong>
                <p>
                  {order
                    ? 'The customer-authorized SSE feed will appear as soon as the order is created.'
                    : 'Place an order to open its live Server-Sent Events tracking feed.'}
                </p>
              </div>
            )}

            {currentTracking && (
              <div className="stream-meta">
                <span>Stream update</span>
                <time dateTime={currentTracking.updated_at}>
                  {formatTime(currentTracking.updated_at)}
                </time>
              </div>
            )}
          </section>

          <section className="panel connection-panel">
            <div className="connection-heading">
              <span className="backend-icon" aria-hidden="true">⌘</span>
              <div>
                <p className="eyebrow">BACKEND LINK</p>
                <strong>Spring Boot API</strong>
              </div>
            </div>
            <div className="endpoint-line">
              <span className={`connection-dot ${backendLink}`} />
              <code>
                {import.meta.env.VITE_API_BASE_URL ||
                  'Vite proxy → http://localhost:8080'}
              </code>
            </div>
            <p>
              The UI calls the real order, dispatch, rider, and tracking endpoints.
              Demo payments use an evaluation-only route.
            </p>
            {actors && (
              <button className="text-button" onClick={() => void clearDemo()}>
                Clear this screen
              </button>
            )}
          </section>

          <p className="safety-note">
            <span aria-hidden="true">i</span>
            Demo actors and payment simulation are disabled in the production
            profile. This is not a real checkout.
          </p>
        </aside>
      </div>

      <footer className="footer">
        <span>Tomato Live · learning demo</span>
        {order && <span>Order {order.id.slice(0, 8)}…</span>}
      </footer>
    </main>
  )
}

function PanelHeading({
  number,
  title,
  subtitle,
}: {
  number: string
  title: string
  subtitle: string
}) {
  return (
    <div className="panel-heading">
      <span className="panel-number">{number}</span>
      <div>
        <h2>{title}</h2>
        <p>{subtitle}</p>
      </div>
    </div>
  )
}

function ActorPill({ role, id }: { role: string; id: string }) {
  return (
    <span className="actor-pill">
      <span className="actor-dot" />
      {role}
      <code>{id.slice(0, 8)}</code>
    </span>
  )
}

function streamLabel(state: StreamState) {
  switch (state) {
    case 'connecting':
      return 'CONNECTING'
    case 'live':
      return 'LIVE'
    case 'closed':
      return 'CLOSED'
    case 'error':
      return 'ERROR'
    default:
      return 'WAITING'
  }
}

function errorMessage(reason: unknown) {
  return reason instanceof Error ? reason.message : 'An unexpected error occurred.'
}

function App() {
  const [session, setSession] = useState(readAuthSession)
  const [demoMode, setDemoMode] = useState(() =>
    new URLSearchParams(window.location.search).get('demo') === 'true' ||
    window.location.hash.startsWith('#demo=') ||
    Boolean(window.sessionStorage.getItem('tomato-live-shared-demo')),
  )

  function signIn(authSession: AuthSession) {
    window.sessionStorage.setItem(
      'tomato-live-auth',
      JSON.stringify(authSession),
    )
    setSession(authSession)
  }

  function signOut() {
    window.sessionStorage.removeItem('tomato-live-auth')
    setSession(null)
  }

  function openDemo() {
    window.history.replaceState(null, '', `${window.location.pathname}?demo=true`)
    setDemoMode(true)
  }

  if (demoMode) return <DemoApp />
  if (!session) {
    return <AuthPage onAuthenticated={signIn} onOpenDemo={openDemo} />
  }
  return <RoleDashboard session={session} onLogout={signOut} />
}

function readAuthSession(): AuthSession | null {
  const encoded = window.sessionStorage.getItem('tomato-live-auth')
  if (!encoded) return null
  try {
    const value = JSON.parse(encoded) as Partial<AuthSession>
    const roles: AccountRole[] = ['CUSTOMER', 'RESTAURANT', 'RIDER']
    if (
      typeof value.id === 'string' &&
      typeof value.displayName === 'string' &&
      typeof value.email === 'string' &&
      typeof value.token === 'string' &&
      value.role &&
      roles.includes(value.role)
    ) {
      return {
        id: value.id,
        displayName: value.displayName,
        email: value.email,
        role: value.role,
        token: value.token,
      }
    }
  } catch {
    window.sessionStorage.removeItem('tomato-live-auth')
  }
  return null
}

export default App
