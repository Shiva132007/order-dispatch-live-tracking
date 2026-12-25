export type OrderStatus =
  | 'PLACED'
  | 'ACCEPTED'
  | 'READY'
  | 'PICKED_UP'
  | 'DELIVERED'
  | 'CANCELLED'

export type AccountRole = 'CUSTOMER' | 'RESTAURANT' | 'RIDER'

export interface AuthSession {
  id: string
  displayName: string
  email: string
  role: AccountRole
  token: string
}

export interface RegisterAccount {
  displayName: string
  email: string
  password: string
  role: AccountRole
  latitude?: number
  longitude?: number
}

export interface Restaurant {
  id: string
  displayName: string
}

export interface DemoActor {
  id: string
  token: string
  capacity?: number
}

export interface DemoActors {
  riders: DemoActor[]
  restaurants: DemoActor[]
  customers: DemoActor[]
}

export interface Order {
  id: string
  status: OrderStatus
  total: string
}

export interface RiderOffer {
  offer_id: string
  order_id: string
}

export interface TrackingSnapshot {
  order_id: string
  status: OrderStatus
  rider_location: {
    rider_id: string
    lat: number
    lng: number
    updated_at: string
    online: boolean
  } | null
  eta_minutes: number | null
  updated_at: string
}

export interface SupportAnswer {
  orderId: string
  status: OrderStatus
  answer: string
  delayReason: string
  evidence: string[]
  etaMinutes: number | null
}

export interface SharedDemo {
  orderId: string
  customer: DemoActor
  rider: DemoActor
  latitude: string
  longitude: string
}

interface ApiErrorBody {
  message?: string
  error?: string
}

const apiBaseUrl = (import.meta.env.VITE_API_BASE_URL ?? '').replace(/\/$/, '')

async function request<T>(
  path: string,
  options: RequestInit = {},
): Promise<T> {
  const headers = new Headers(options.headers)
  if (options.body && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json')
  }

  const response = await fetch(`${apiBaseUrl}${path}`, {
    ...options,
    headers,
  })
  const responseText = await response.text()
  let responseBody: unknown

  if (responseText) {
    try {
      responseBody = JSON.parse(responseText) as unknown
    } catch {
      responseBody = responseText
    }
  }

  if (!response.ok) {
    const body = responseBody as ApiErrorBody | undefined
    const message =
      typeof body === 'object' && body !== null && body.message
        ? body.message
        : typeof body === 'object' && body !== null && body.error
          ? body.error
          : `Request failed (${response.status} ${response.statusText})`
    throw new Error(message)
  }

  return responseBody as T
}

function authorization(token: string): HeadersInit {
  return { Authorization: `Bearer ${token}` }
}

export const api = {
  checkHealth: () => request<{ status: string }>('/actuator/health/readiness'),

  registerAccount: (account: RegisterAccount) =>
    request<AuthSession>('/api/auth/register', {
      method: 'POST',
      body: JSON.stringify(account),
    }),

  loginAccount: (credentials: {
    email: string
    password: string
    role: AccountRole
  }) =>
    request<AuthSession>('/api/auth/login', {
      method: 'POST',
      body: JSON.stringify(credentials),
    }),

  listRestaurants: (token: string) =>
    request<Restaurant[]>('/api/restaurants', {
      headers: authorization(token),
    }),

  listCustomerOrders: (token: string) =>
    request<Order[]>('/api/orders', {
      headers: authorization(token),
    }),

  listRestaurantOrders: (token: string) =>
    request<Order[]>('/api/orders/restaurant', {
      headers: authorization(token),
    }),

  listRiderOrders: (token: string) =>
    request<Order[]>('/api/orders/rider', {
      headers: authorization(token),
    }),

  createDemoActors: (near: { lat: number; lng: number }, accessKey: string) =>
    request<DemoActors>('/api/eval/actors', {
      method: 'POST',
      headers: { 'X-Demo-Access-Key': accessKey },
      body: JSON.stringify({
        riders: 1,
        restaurants: 1,
        customers: 1,
        near,
        rider_capacity: 2,
      }),
    }),

  createOrder: (token: string, restaurantId: string, total: string) =>
    request<Order>('/api/orders', {
      method: 'POST',
      headers: {
        ...authorization(token),
        'Idempotency-Key': crypto.randomUUID(),
      },
      body: JSON.stringify({ restaurantId, total }),
    }),

  getOrder: (token: string, orderId: string) =>
    request<Order>(`/api/orders/${orderId}`, {
      headers: authorization(token),
    }),

  changeOrderStatus: (token: string, orderId: string, status: OrderStatus) =>
    request<Order>(`/api/orders/${orderId}/status`, {
      method: 'POST',
      headers: authorization(token),
      body: JSON.stringify({ status }),
    }),

  askSupport: (token: string, orderId: string, question: string) =>
    request<SupportAnswer>('/api/support/ask', {
      method: 'POST',
      headers: authorization(token),
      body: JSON.stringify({ orderId, question }),
    }),

  simulatePayment: (orderId: string, accessKey: string) =>
    request<{ processed: boolean; duplicate: boolean }>(
      `/api/eval/payments/${orderId}/succeed`,
      {
        method: 'POST',
        headers: { 'X-Demo-Access-Key': accessKey },
      },
    ),

  updateRiderLocation: (
    riderId: string,
    token: string,
    lat: number,
    lng: number,
  ) =>
    request<void>(`/api/riders/${riderId}/location`, {
      method: 'POST',
      headers: authorization(token),
      body: JSON.stringify({ lat, lng }),
    }),

  getRiderOffers: (riderId: string, token: string) =>
    request<{ offers: RiderOffer[] }>(`/api/riders/${riderId}/offers`, {
      headers: authorization(token),
    }),

  acceptRiderOffer: (
    riderId: string,
    token: string,
    offerId: string,
  ) =>
    request<{ order_id: string; offer_id: string; status: string }>(
      `/api/riders/${riderId}/offers/${offerId}/accept`,
      {
        method: 'POST',
        headers: authorization(token),
      },
    ),

  subscribeToTracking: async (
    orderId: string,
    token: string,
    signal: AbortSignal,
    onSnapshot: (snapshot: TrackingSnapshot) => void,
    onConnected: () => void,
  ) => {
    const response = await fetch(
      `${apiBaseUrl}/api/orders/${orderId}/track`,
      {
        headers: {
          ...authorization(token),
          Accept: 'text/event-stream',
        },
        signal,
      },
    )

    if (!response.ok) {
      const body = (await response.json().catch(() => undefined)) as
        | ApiErrorBody
        | undefined
      throw new Error(
        body?.message ??
          `Tracking request failed (${response.status} ${response.statusText})`,
      )
    }
    if (!response.body) {
      throw new Error('The browser does not support streaming this response')
    }

    onConnected()
    const reader = response.body.getReader()
    const decoder = new TextDecoder()
    let buffer = ''

    const dispatchFrame = (frame: string) => {
      let eventName = 'message'
      const data: string[] = []

      for (const line of frame.split(/\r?\n/)) {
        if (line.startsWith('event:')) {
          eventName = line.slice(6).trim()
        } else if (line.startsWith('data:')) {
          data.push(line.slice(5).trimStart())
        }
      }

      if (eventName === 'tracking' && data.length > 0) {
        onSnapshot(JSON.parse(data.join('\n')) as TrackingSnapshot)
      }
    }

    while (true) {
      const { done, value } = await reader.read()
      buffer += decoder.decode(value, { stream: !done })
      buffer = buffer.replace(/\r\n/g, '\n')

      let frameEnd = buffer.indexOf('\n\n')
      while (frameEnd >= 0) {
        dispatchFrame(buffer.slice(0, frameEnd))
        buffer = buffer.slice(frameEnd + 2)
        frameEnd = buffer.indexOf('\n\n')
      }

      if (done) {
        break
      }
    }
  },
}
