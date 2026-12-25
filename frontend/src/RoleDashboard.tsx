import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react'
import {
  api,
  type AccountRole,
  type AuthSession,
  type Order,
  type OrderStatus,
  type Restaurant,
  type RiderOffer,
  type SupportAnswer,
  type TrackingSnapshot,
} from './api'
import './RoleDashboard.css'
import LiveRiderMap from './LiveRiderMap'

interface RoleDashboardProps {
  session: AuthSession
  onLogout: () => void
}

const roleCopy: Record<AccountRole, { title: string; description: string }> = {
  CUSTOMER: {
    title: 'Your orders',
    description: 'Choose a food shop, place an order, and follow the delivery.',
  },
  RESTAURANT: {
    title: 'Food shop orders',
    description: 'Review incoming orders and send ready orders to dispatch.',
  },
  RIDER: {
    title: 'Delivery desk',
    description: 'Stay online, accept nearby offers, and complete deliveries.',
  },
}

function formatStatus(status: OrderStatus) {
  return status.replace('_', ' ').toLowerCase()
}

function formatTime(value: string) {
  return new Intl.DateTimeFormat(undefined, {
    hour: 'numeric',
    minute: '2-digit',
  }).format(new Date(value))
}

export default function RoleDashboard({
  session,
  onLogout,
}: RoleDashboardProps) {
  const [orders, setOrders] = useState<Order[]>([])
  const [restaurants, setRestaurants] = useState<Restaurant[]>([])
  const [offers, setOffers] = useState<RiderOffer[]>([])
  const [selectedOrder, setSelectedOrder] = useState<Order | null>(null)
  const [tracking, setTracking] = useState<TrackingSnapshot | null>(null)
  const [streamOnline, setStreamOnline] = useState(false)
  const [backendOnline, setBackendOnline] = useState(false)
  const [restaurantId, setRestaurantId] = useState('')
  const [amount, setAmount] = useState('24.00')
  const [demoKey, setDemoKey] = useState(
    () => window.sessionStorage.getItem('tomato-live-access-key') ?? '',
  )
  const [latitude, setLatitude] = useState(
    () => window.sessionStorage.getItem('tomato-live-rider-lat') ?? '37.7749',
  )
  const [longitude, setLongitude] = useState(
    () => window.sessionStorage.getItem('tomato-live-rider-lng') ?? '-122.4194',
  )
  const riderCoordinatesRef = useRef({ latitude, longitude })
  const [lastPing, setLastPing] = useState<string | null>(null)
  const [deviceLocationEnabled, setDeviceLocationEnabled] = useState(false)
  const [locationError, setLocationError] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [supportQuestion, setSupportQuestion] = useState('Where is my order?')
  const [supportAnswer, setSupportAnswer] = useState<SupportAnswer | null>(null)
  const [supportBusy, setSupportBusy] = useState(false)
  const copy = roleCopy[session.role]
  const selectedOrderId = selectedOrder?.id
  const riderCoordinatesValid =
    Number.isFinite(Number(latitude)) &&
    Number.isFinite(Number(longitude)) &&
    Number(latitude) >= -90 &&
    Number(latitude) <= 90 &&
    Number(longitude) >= -180 &&
    Number(longitude) <= 180

  useEffect(() => {
    riderCoordinatesRef.current = { latitude, longitude }
  }, [latitude, longitude])

  const refresh = useCallback(async () => {
    try {
      if (session.role === 'CUSTOMER') {
        const [nextRestaurants, nextOrders] = await Promise.all([
          api.listRestaurants(session.token),
          api.listCustomerOrders(session.token),
        ])
        setRestaurants(nextRestaurants)
        setOrders(nextOrders)
        setRestaurantId((current) =>
          current || nextRestaurants[0]?.id || '',
        )
        setSelectedOrder((current) =>
          current
            ? nextOrders.find((order) => order.id === current.id) ?? current
            : null,
        )
      } else if (session.role === 'RESTAURANT') {
        const nextOrders = await api.listRestaurantOrders(session.token)
        setOrders(nextOrders)
        setSelectedOrder((current) =>
          current
            ? nextOrders.find((order) => order.id === current.id) ?? current
            : null,
        )
      } else {
        const [nextOrders, result] = await Promise.all([
          api.listRiderOrders(session.token),
          api.getRiderOffers(session.id, session.token),
        ])
        setOrders(nextOrders)
        setOffers(result.offers)
        setSelectedOrder((current) =>
          current
            ? nextOrders.find((order) => order.id === current.id) ?? current
            : nextOrders.find(
                (order) =>
                  order.status === 'READY' || order.status === 'PICKED_UP',
              ) ?? null,
        )
      }
      setError('')
    } catch (reason) {
      setError(errorMessage(reason))
    }
  }, [session])

  useEffect(() => {
    let active = true
    const check = async () => {
      try {
        await api.checkHealth()
        if (active) setBackendOnline(true)
      } catch {
        if (active) setBackendOnline(false)
      }
    }
    void check()
    const timer = window.setInterval(() => void check(), 15000)
    return () => {
      active = false
      window.clearInterval(timer)
    }
  }, [])

  useEffect(() => {
    const initialLoad = window.setTimeout(() => void refresh(), 0)
    const timer = window.setInterval(() => void refresh(), 4000)
    return () => {
      window.clearTimeout(initialLoad)
      window.clearInterval(timer)
    }
  }, [refresh])

  useEffect(() => {
    if (session.role !== 'RIDER') return
    let active = true
    const ping = async () => {
      const lat = Number(riderCoordinatesRef.current.latitude)
      const lng = Number(riderCoordinatesRef.current.longitude)
      if (
        !Number.isFinite(lat) ||
        !Number.isFinite(lng) ||
        lat < -90 ||
        lat > 90 ||
        lng < -180 ||
        lng > 180
      ) {
        return
      }
      try {
        await api.updateRiderLocation(session.id, session.token, lat, lng)
        if (active) {
          setLastPing(new Date().toISOString())
          window.sessionStorage.setItem('tomato-live-rider-lat', String(lat))
          window.sessionStorage.setItem('tomato-live-rider-lng', String(lng))
        }
      } catch (reason) {
        if (active) setError(errorMessage(reason))
      }
    }
    void ping()
    const timer = window.setInterval(() => void ping(), 5000)
    return () => {
      active = false
      window.clearInterval(timer)
    }
  }, [session])

  useEffect(() => {
    if (session.role !== 'RIDER' || !deviceLocationEnabled) return

    const watchId = navigator.geolocation.watchPosition(
      (position) => {
        setLatitude(position.coords.latitude.toFixed(6))
        setLongitude(position.coords.longitude.toFixed(6))
        setLocationError('')
      },
      (reason) => {
        setLocationError(reason.message || 'Device location is unavailable.')
      },
      { enableHighAccuracy: true, maximumAge: 2000, timeout: 15000 },
    )
    return () => navigator.geolocation.clearWatch(watchId)
  }, [deviceLocationEnabled, session.role])

  useEffect(() => {
    if (session.role !== 'CUSTOMER' || !selectedOrderId) return
    const orderId = selectedOrderId
    const controller = new AbortController()
    void api
      .subscribeToTracking(
        orderId,
        session.token,
        controller.signal,
        (snapshot) => {
          setTracking(snapshot)
          setSelectedOrder((current) =>
            current?.id === snapshot.order_id
              ? { ...current, status: snapshot.status }
              : current,
          )
        },
        () => setStreamOnline(true),
      )
      .then(() => setStreamOnline(false))
      .catch((reason: unknown) => {
        if (!controller.signal.aborted) {
          setStreamOnline(false)
          setError(errorMessage(reason))
        }
      })
    return () => controller.abort()
  }, [selectedOrderId, session])

  async function runAction(action: () => Promise<void>) {
    if (busy) return
    setBusy(true)
    setError('')
    setNotice('')
    try {
      await action()
    } catch (reason) {
      setError(errorMessage(reason))
    } finally {
      setBusy(false)
    }
  }

  async function placeOrder() {
    const total = Number(amount)
    if (!restaurantId) throw new Error('No registered food shops are available yet.')
    if (!Number.isFinite(total) || total <= 0) {
      throw new Error('Enter an order total greater than zero.')
    }
    const order = await api.createOrder(
      session.token,
      restaurantId,
      total.toFixed(2),
    )
    setSelectedOrder(order)
    setTracking(null)
    setStreamOnline(false)
    setNotice('Order placed. Add the demo access key to simulate payment.')
    await refresh()
    setSelectedOrder(order)
  }

  async function simulatePayment() {
    if (!selectedOrder) return
    if (!demoKey.trim()) {
      throw new Error('Enter the Render demo access key to simulate payment.')
    }
    await api.simulatePayment(selectedOrder.id, demoKey.trim())
    window.sessionStorage.setItem('tomato-live-access-key', demoKey.trim())
    setSelectedOrder({ ...selectedOrder, status: 'ACCEPTED' })
    setNotice('Demo payment confirmed. No real payment was taken.')
    await refresh()
  }

  function selectCustomerOrder(order: Order) {
    setSelectedOrder(order)
    setTracking(null)
    setStreamOnline(false)
    setSupportAnswer(null)
  }

  async function askSupport(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (session.role !== 'CUSTOMER' || !selectedOrder || supportBusy) return
    setSupportBusy(true)
    setError('')
    try {
      const response = await api.askSupport(
        session.token,
        selectedOrder.id,
        supportQuestion,
      )
      setSupportAnswer(response)
    } catch (reason) {
      setError(errorMessage(reason))
    } finally {
      setSupportBusy(false)
    }
  }

  async function markReady(order: Order) {
    await api.changeOrderStatus(session.token, order.id, 'READY')
    setNotice('Order marked ready. Dispatch is finding an available delivery person.')
    await refresh()
  }

  async function acceptOffer(offer: RiderOffer) {
    await api.acceptRiderOffer(session.id, session.token, offer.offer_id)
    const order = await api.getOrder(session.token, offer.order_id)
    setSelectedOrder(order)
    setNotice('Delivery accepted. Keep location sharing enabled while you travel.')
    await refresh()
  }

  async function updateRiderStatus(status: 'PICKED_UP' | 'DELIVERED') {
    if (!selectedOrder) return
    const order = await api.changeOrderStatus(
      session.token,
      selectedOrder.id,
      status,
    )
    setSelectedOrder(order)
    setNotice(status === 'DELIVERED' ? 'Delivery completed.' : 'Pickup confirmed.')
    await refresh()
  }

  const activeOrder =
    selectedOrder ??
    (session.role === 'RIDER'
      ? orders.find((order) => order.status === 'READY' || order.status === 'PICKED_UP')
      : null)

  return (
    <main className={`role-app role-app-${session.role.toLowerCase()}`}>
      <header className="role-topbar">
        <a className="brand" href="/" aria-label="Tomato Live home">
          <span className="brand-mark" aria-hidden="true">T</span>
          <span>tomato<span className="brand-light">live</span></span>
        </a>
        <div className="role-topbar-right">
          <span className={`role-connection ${backendOnline ? 'online' : ''}`}>
            <span />
            {backendOnline ? 'API connected' : 'Connecting'}
          </span>
          <span className="role-profile">
            <span className="role-avatar">{session.displayName.slice(0, 1).toUpperCase()}</span>
            <span>
              <strong>{session.displayName}</strong>
              <small>{roleName(session.role)}</small>
            </span>
          </span>
          <button className="role-logout" onClick={onLogout}>Sign out</button>
        </div>
      </header>

      <section className="role-welcome">
        <div>
          <p className="eyebrow">{roleName(session.role)} WORKSPACE</p>
          <h1>{copy.title}</h1>
          <p>{copy.description}</p>
        </div>
        <span className="role-welcome-icon" aria-hidden="true">
          {session.role === 'CUSTOMER' ? '⌂' : session.role === 'RIDER' ? '↗' : '✳'}
        </span>
      </section>

      {error && <div className="role-alert role-alert-error" role="alert">{error}</div>}
      {notice && <div className="role-alert role-alert-success" role="status">{notice}</div>}

      {session.role === 'CUSTOMER' && (
        <div className="role-content customer-content">
          <section className="role-card customer-create">
            <p className="role-card-label">START AN ORDER</p>
            <h2>What sounds good?</h2>
            {restaurants.length > 0 ? (
              <div className="customer-order-form">
                <label className="role-field">
                  <span>Food shop</span>
                  <select
                    value={restaurantId}
                    onChange={(event) => setRestaurantId(event.target.value)}
                  >
                    {restaurants.map((restaurant) => (
                      <option key={restaurant.id} value={restaurant.id}>
                        {restaurant.displayName}
                      </option>
                    ))}
                  </select>
                </label>
                <label className="role-field total-field">
                  <span>Order total (USD)</span>
                  <input
                    type="number"
                    min="0.01"
                    step="0.01"
                    value={amount}
                    onChange={(event) => setAmount(event.target.value)}
                  />
                </label>
                <button
                  className="role-primary"
                  disabled={busy || Boolean(selectedOrder && !isFinished(selectedOrder.status))}
                  onClick={() => void runAction(placeOrder)}
                >
                  Place order <span aria-hidden="true">→</span>
                </button>
              </div>
            ) : (
              <p className="role-empty-copy">
                No food shops have registered yet. Create a food shop owner account
                on another device, then come back here.
              </p>
            )}
            {selectedOrder?.status === 'PLACED' && (
              <div className="demo-payment">
                <label className="role-field">
                  <span>Render demo access key</span>
                  <input
                    autoComplete="off"
                    type="password"
                    value={demoKey}
                    onChange={(event) => setDemoKey(event.target.value)}
                    placeholder="Required for demo payment only"
                  />
                </label>
                <button
                  className="role-secondary"
                  disabled={busy}
                  onClick={() => void runAction(simulatePayment)}
                >
                  Simulate payment
                </button>
              </div>
            )}
          </section>

          <section className="role-card">
            <div className="role-section-heading">
              <div>
                <p className="role-card-label">YOUR ACCOUNT</p>
                <h2>Order history</h2>
              </div>
              <span className="role-count">{orders.length}</span>
            </div>
            <OrderList
              orders={orders}
              selectedId={selectedOrder?.id}
              onSelect={selectCustomerOrder}
              emptyMessage="Your orders will appear here."
            />
            {selectedOrder && (
              <div className="customer-payment-summary">
                <div className="role-section-heading">
                  <div>
                    <p className="role-card-label">LIVE DELIVERY</p>
                    <h3>{selectedOrder.status.replace('_', ' ')}</h3>
                  </div>
                  <span className={`role-live-pill ${streamOnline ? 'live' : ''}`}>
                    {streamOnline ? 'LIVE' : 'CONNECTING'}
                  </span>
                </div>
                {tracking?.order_id === selectedOrder.id ? (
                  <>
                    <LiveRiderMap location={tracking.rider_location} />
                    <div className="tracking-summary">
                    <span>
                      Rider location:{' '}
                      {tracking.rider_location
                        ? `${tracking.rider_location.lat.toFixed(4)}, ${tracking.rider_location.lng.toFixed(4)}`
                        : 'Waiting for rider'}
                    </span>
                    <strong>
                      ETA{' '}
                      {tracking.eta_minutes == null
                        ? '—'
                        : tracking.eta_minutes < 1
                          ? '<1 min'
                          : `${tracking.eta_minutes} min`}
                    </strong>
                    {tracking.rider_location && (
                      <small>
                        Last update {formatTime(tracking.rider_location.updated_at)}
                      </small>
                    )}
                    </div>
                  </>
                ) : (
                  <p className="role-empty-copy">Waiting for live tracking updates.</p>
                )}
                <section className="customer-support" aria-label="Order support">
                  <h4>Ask about this order</h4>
                  <form onSubmit={(event) => void askSupport(event)}>
                    <input
                      aria-label="Question about your order"
                      maxLength={1000}
                      value={supportQuestion}
                      onChange={(event) => setSupportQuestion(event.target.value)}
                    />
                    <button
                      className="role-secondary"
                      disabled={busy || supportBusy || !supportQuestion.trim()}
                      type="submit"
                    >
                      {supportBusy ? 'Checking…' : 'Ask'}
                    </button>
                  </form>
                  {supportAnswer && (
                    <p role="status">{supportAnswer.answer}</p>
                  )}
                </section>
              </div>
            )}
          </section>
        </div>
      )}

      {session.role === 'RESTAURANT' && (
        <section className="role-card owner-orders">
          <div className="role-section-heading">
            <div>
              <p className="role-card-label">YOUR FOOD SHOP</p>
              <h2>Incoming orders</h2>
            </div>
            <span className="role-count">{orders.length}</span>
          </div>
          <div className="owner-order-list">
            {orders.length === 0 ? (
              <p className="role-empty-copy">
                New customer orders will show here automatically.
              </p>
            ) : (
              orders.map((order) => (
                <div className="owner-order-row" key={order.id}>
                  <OrderDetails order={order} />
                  {order.status === 'ACCEPTED' ? (
                    <button
                      className="role-primary compact"
                      disabled={busy}
                      onClick={() => void runAction(() => markReady(order))}
                    >
                      Mark ready
                    </button>
                  ) : (
                    <span className={`role-status status-${order.status.toLowerCase()}`}>
                      {formatStatus(order.status)}
                    </span>
                  )}
                </div>
              ))
            )}
          </div>
        </section>
      )}

      {session.role === 'RIDER' && (
        <div className="role-content rider-content">
          <section className="role-card rider-location-card">
            <p className="role-card-label">YOUR AVAILABILITY</p>
            <h2>{lastPing ? 'You are online' : 'Go online for offers'}</h2>
            <p className="role-empty-copy">
              Location refreshes every five seconds. Keep this page open while testing.
            </p>
            <div className="rider-coordinate-fields">
              <label className="role-field">
                <span>Latitude</span>
                <input
                  inputMode="decimal"
                  value={latitude}
                  onChange={(event) => setLatitude(event.target.value)}
                />
              </label>
              <label className="role-field">
                <span>Longitude</span>
                <input
                  inputMode="decimal"
                  value={longitude}
                  onChange={(event) => setLongitude(event.target.value)}
                />
              </label>
            </div>
            <button
              className="role-secondary full location-sharing-button"
              onClick={() => {
                setLocationError('')
                if (!deviceLocationEnabled && !navigator.geolocation) {
                  setLocationError('This browser does not provide device location.')
                  return
                }
                setDeviceLocationEnabled((enabled) => !enabled)
              }}
            >
              {deviceLocationEnabled
                ? 'Stop device GPS sharing'
                : 'Share device GPS location'}
            </button>
            {locationError && (
              <p className="location-sharing-error">{locationError}</p>
            )}
            {deviceLocationEnabled && !locationError && (
              <p className="location-sharing-hint">
                Allow location access and keep this page open while riding.
              </p>
            )}
            <span className="rider-ping-status">
              <span
                className={
                  lastPing && riderCoordinatesValid
                    ? 'ping-dot online'
                    : 'ping-dot'
                }
              />
              {!riderCoordinatesValid
                ? 'Enter a valid latitude and longitude'
                : lastPing
                  ? `Last location update ${formatTime(lastPing)}`
                  : 'Waiting for location update'}
            </span>
          </section>

          <section className="role-card">
            <div className="role-section-heading">
              <div>
                <p className="role-card-label">DISPATCH</p>
                <h2>Delivery offers</h2>
              </div>
              <span className="role-count">{offers.length}</span>
            </div>
            {offers.length === 0 ? (
              <p className="role-empty-copy">
                No offers yet. A food shop will send one when a paid order is ready.
              </p>
            ) : (
              <div className="rider-offers">
                {offers.map((offer) => (
                  <div className="rider-offer-row" key={offer.offer_id}>
                    <div>
                      <span className="role-card-label">NEW DELIVERY</span>
                      <strong>Order {offer.order_id.slice(0, 8)}</strong>
                    </div>
                    <button
                      className="role-primary compact"
                      disabled={busy}
                      onClick={() => void runAction(() => acceptOffer(offer))}
                    >
                      Accept offer
                    </button>
                  </div>
                ))}
              </div>
            )}
            {activeOrder && (
              <div className="rider-active-order">
                <div className="role-section-heading">
                  <div>
                    <p className="role-card-label">ACTIVE DELIVERY</p>
                    <h3>{formatStatus(activeOrder.status)}</h3>
                  </div>
                  <span className="rider-order-id">{activeOrder.id.slice(0, 8)}</span>
                </div>
                {activeOrder.status === 'READY' && (
                  <button
                    className="role-secondary full"
                    disabled={busy}
                    onClick={() => void runAction(() => updateRiderStatus('PICKED_UP'))}
                  >
                    Mark picked up
                  </button>
                )}
                {activeOrder.status === 'PICKED_UP' && (
                  <button
                    className="role-primary full"
                    disabled={busy}
                    onClick={() => void runAction(() => updateRiderStatus('DELIVERED'))}
                  >
                    Complete delivery
                  </button>
                )}
                {activeOrder.status === 'DELIVERED' && (
                  <p className="role-empty-copy">Delivery complete. Nice work!</p>
                )}
              </div>
            )}
          </section>
        </div>
      )}

      <footer className="role-footer">
        <span>Tomato Live · {roleName(session.role)} account</span>
        <span>Changes are saved to the shared backend.</span>
      </footer>
    </main>
  )
}

function OrderList({
  orders,
  selectedId,
  onSelect,
  emptyMessage,
}: {
  orders: Order[]
  selectedId?: string
  onSelect: (order: Order) => void
  emptyMessage: string
}) {
  if (orders.length === 0) {
    return <p className="role-empty-copy">{emptyMessage}</p>
  }
  return (
    <div className="customer-order-list">
      {orders.map((order) => (
        <button
          className={`customer-order-row ${selectedId === order.id ? 'active' : ''}`}
          key={order.id}
          onClick={() => onSelect(order)}
        >
          <span>
            <strong>Order {order.id.slice(0, 8)}</strong>
            <small>${Number(order.total).toFixed(2)}</small>
          </span>
          <span className={`role-status status-${order.status.toLowerCase()}`}>
            {formatStatus(order.status)}
          </span>
        </button>
      ))}
    </div>
  )
}

function OrderDetails({ order }: { order: Order }) {
  return (
    <div className="owner-order-details">
      <strong>Order {order.id.slice(0, 8)}</strong>
      <span>${Number(order.total).toFixed(2)}</span>
    </div>
  )
}

function roleName(role: AccountRole) {
  if (role === 'RIDER') return 'Delivery person'
  if (role === 'RESTAURANT') return 'Food shop owner'
  return 'Customer'
}

function isFinished(status: OrderStatus) {
  return status === 'DELIVERED' || status === 'CANCELLED'
}

function errorMessage(reason: unknown) {
  return reason instanceof Error ? reason.message : 'An unexpected error occurred.'
}
