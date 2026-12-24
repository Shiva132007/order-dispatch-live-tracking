import { useEffect, useRef } from 'react'
import L, { type Map as LeafletMap, type Marker } from 'leaflet'
import 'leaflet/dist/leaflet.css'

interface RiderMapLocation {
  lat: number
  lng: number
  online: boolean
}

interface LiveRiderMapProps {
  location: RiderMapLocation | null
}

const DEFAULT_CENTER: L.LatLngExpression = [37.7749, -122.4194]

export default function LiveRiderMap({ location }: LiveRiderMapProps) {
  const containerRef = useRef<HTMLDivElement | null>(null)
  const mapRef = useRef<LeafletMap | null>(null)
  const markerRef = useRef<Marker | null>(null)
  const latitude = location?.lat
  const longitude = location?.lng

  useEffect(() => {
    if (!containerRef.current) return

    const map = L.map(containerRef.current, {
      scrollWheelZoom: false,
      zoomControl: true,
    }).setView(DEFAULT_CENTER, 13)

    L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
      maxZoom: 19,
      attribution: '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap contributors</a>',
    }).addTo(map)

    mapRef.current = map
    return () => {
      markerRef.current = null
      mapRef.current = null
      map.remove()
    }
  }, [])

  useEffect(() => {
    const map = mapRef.current
    if (!map || latitude == null || longitude == null) return

    const position = L.latLng(latitude, longitude)
    if (!markerRef.current) {
      const icon = L.divIcon({
        className: 'live-rider-marker',
        html: '<span></span>',
        iconSize: [28, 28],
        iconAnchor: [14, 14],
      })
      markerRef.current = L.marker(position, { icon })
        .bindTooltip('Delivery person')
        .addTo(map)
    } else {
      markerRef.current.setLatLng(position)
    }

    map.panTo(position, { animate: true, duration: 0.8 })
  }, [latitude, longitude])

  return (
    <div className="live-rider-map-wrap">
      <div
        className="live-rider-map"
        ref={containerRef}
        role="img"
        aria-label={location ? 'Live map showing delivery person location' : 'Map waiting for delivery person location'}
      />
      {!location && (
        <div className="live-rider-map-empty">
          <span>Waiting for the delivery person’s first location update</span>
        </div>
      )}
      {location && !location.online && (
        <div className="live-rider-map-stale">Last known location · rider is offline</div>
      )}
    </div>
  )
}
