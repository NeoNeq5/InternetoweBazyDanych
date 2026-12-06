import { useEffect } from "react"
import {
  CircleMarker,
  MapContainer,
  Marker,
  Polyline,
  Popup,
  TileLayer,
  useMap,
  useMapEvents,
} from "react-leaflet"
import { divIcon, DomEvent, type DivIcon, type LatLngExpression } from "leaflet"

import type { RouteDto, VehicleType } from "@/api/routes"
import type { RouteShapeDto } from "@/api/shapes"
import type { StopDto } from "@/api/stops"
import type { VehicleDto } from "@/api/vehicles"

import "leaflet/dist/leaflet.css"

const WROCLAW_CENTER: LatLngExpression = [51.1079, 17.0385]

const vehicleIconCache = new Map<string, DivIcon>()

function escapeHtml(text: string): string {
  return text
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;")
    .replaceAll("'", "&#39;")
}

function getVehicleIcon(line: string, vehicleType: VehicleType): DivIcon {
  const key = `${vehicleType}:${line}`
  const cached = vehicleIconCache.get(key)
  if (cached) {
    return cached
  }
  const isTram = vehicleType === "TRAM"
  const bg = isTram ? "var(--tram)" : "var(--bus)"
  const fg = isTram ? "var(--primary-foreground)" : "var(--bus-foreground)"
  const safeLine = escapeHtml(line)

  const icon = divIcon({
    className: "transit-vehicle-marker",
    html: `<span style="display:inline-flex;align-items:center;justify-content:center;min-width:28px;height:22px;padding:0 6px;border-radius:9999px;background:${bg};color:${fg};border:2px solid #ffffff;box-shadow:0 2px 6px rgba(0,0,0,0.35);font-size:11px;font-weight:700;line-height:1;font-variant-numeric:tabular-nums;white-space:nowrap;">${safeLine}</span>`,
    iconSize: [28, 22],
    iconAnchor: [14, 11],
    popupAnchor: [0, -12],
  })
  vehicleIconCache.set(key, icon)
  return icon
}

function formatTime(iso: string): string {
  const date = new Date(iso)
  if (Number.isNaN(date.getTime())) {
    return ""
  }
  return date.toLocaleTimeString("pl-PL", {
    hour: "2-digit",
    minute: "2-digit",
    second: "2-digit",
  })
}

function FitView({
  stops,
  shapes,
}: {
  stops: StopDto[]
  shapes: RouteShapeDto[]
}) {
  const map = useMap()

  useEffect(() => {
    const points: LatLngExpression[] = []
    for (const shape of shapes) {
      for (const [lat, lon] of shape.points) {
        points.push([lat, lon])
      }
    }
    for (const stop of stops) {
      points.push([stop.lat, stop.lon])
    }
    if (points.length === 0) {
      map.setView(WROCLAW_CENTER, 12)
      return
    }
    if (points.length === 1) {
      map.setView(points[0], 15)
      return
    }
    map.fitBounds(points as [number, number][], {
      padding: [36, 36],
      maxZoom: 15,
    })
  }, [map, shapes, stops])

  return null
}

function MapInteraction({
  highlightedStopId,
  onDeselectStop,
}: {
  highlightedStopId: string | null
  onDeselectStop?: () => void
}) {
  const map = useMap()

  useMapEvents({
    click: () => {
      onDeselectStop?.()
    },
  })

  useEffect(() => {
    if (!highlightedStopId) {
      map.closePopup()
    }
  }, [highlightedStopId, map])

  return null
}

export function TransitMap({
  stops,
  highlightedStopId,
  onSelectStop,
  onDeselectStop,
  shapes,
  route,
  vehicles = [],
}: {
  stops: StopDto[]
  highlightedStopId: string | null
  onSelectStop: (stopId: string) => void
  onDeselectStop?: () => void
  shapes: RouteShapeDto[]
  route: RouteDto | null
  vehicles?: VehicleDto[]
}) {
  const lineColor =
    route?.vehicleType === "BUS"
      ? "oklch(0.62 0.12 75)"
      : "oklch(0.42 0.12 255)"

  return (
    <MapContainer
      center={WROCLAW_CENTER}
      zoom={12}
      className="h-full min-h-[28rem] w-full"
      scrollWheelZoom
    >
      <TileLayer
        attribution='&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>'
        url="https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png"
      />
      <FitView stops={stops} shapes={shapes} />
      <MapInteraction
        highlightedStopId={highlightedStopId}
        onDeselectStop={onDeselectStop}
      />
      {shapes.map((shape) => (
        <Polyline
          key={shape.directionId}
          positions={shape.points}
          pathOptions={{
            color: lineColor,
            weight: 5,
            opacity: 0.9,
          }}
        />
      ))}
      {stops.map((stop) => {
        const active = stop.id === highlightedStopId
        return (
          <CircleMarker
            key={stop.id}
            center={[stop.lat, stop.lon]}
            radius={active ? 8 : 5}
            pathOptions={{
              color: active ? "oklch(0.22 0.03 255)" : "oklch(0.45 0.02 255)",
              fillColor: active
                ? "oklch(0.42 0.12 255)"
                : "oklch(0.97 0.01 95)",
              fillOpacity: 1,
              weight: active ? 2 : 1,
            }}
            eventHandlers={{
              click: (event) => {
                DomEvent.stopPropagation(event)
                onSelectStop(stop.id)
              },
            }}
          >
            <Popup>
              <p className="m-0 text-sm font-medium">{stop.name}</p>
              <p className="m-0 text-xs text-muted-foreground">
                {stop.lat.toFixed(5)}, {stop.lon.toFixed(5)}
              </p>
            </Popup>
          </CircleMarker>
        )
      })}
      {vehicles.map((vehicle) => (
        <Marker
          key={vehicle.courseId}
          position={[vehicle.lat, vehicle.lon]}
          icon={getVehicleIcon(vehicle.line, vehicle.vehicleType)}
          zIndexOffset={500}
        >
          <Popup>
            <p className="m-0 text-sm font-medium">
              Linia {vehicle.line} ·{" "}
              {vehicle.vehicleType === "TRAM" ? "tramwaj" : "autobus"}
            </p>
            <p className="m-0 text-xs text-muted-foreground tabular-nums">
              Kurs #{vehicle.courseId}
              {vehicle.updatedAt
                ? ` · aktualizacja ${formatTime(vehicle.updatedAt)}`
                : ""}
            </p>
            <p className="m-0 text-xs text-muted-foreground tabular-nums">
              {vehicle.lat.toFixed(5)}, {vehicle.lon.toFixed(5)}
            </p>
          </Popup>
        </Marker>
      ))}
    </MapContainer>
  )
}
