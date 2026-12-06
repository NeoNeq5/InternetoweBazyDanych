import { useEffect } from "react"
import {
  CircleMarker,
  MapContainer,
  Marker,
  Polyline,
  Popup,
  TileLayer,
  Tooltip,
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

const HEADSIGN_LABEL_MAX = 12

function shortenHeadsign(headsign: string): string {
  return headsign.length > HEADSIGN_LABEL_MAX
    ? `${headsign.slice(0, HEADSIGN_LABEL_MAX - 1).trimEnd()}…`
    : headsign
}

/**
 * Marker with the line number. Direction 0 is filled, direction 1 outlined, so the two directions of
 * one line are told apart at a glance; with `headsign` it becomes a two-line box: number on top,
 * terminus below.
 */
function getVehicleIcon(
  line: string,
  vehicleType: VehicleType,
  directionId: number | null,
  headsign: string | null
): DivIcon {
  const label = headsign ? shortenHeadsign(headsign) : ""
  const key = `${vehicleType}:${line}:${directionId ?? "-"}:${label}`
  const cached = vehicleIconCache.get(key)
  if (cached) {
    return cached
  }
  const isTram = vehicleType === "TRAM"
  const outlined = directionId === 1
  const lineColor = isTram ? "var(--tram)" : "var(--bus)"
  // Map tiles stay light in dark mode, so the outlined variant uses fixed dark text.
  const background = outlined ? "#ffffff" : lineColor
  const color = outlined
    ? isTram
      ? "oklch(0.39 0.12 255)"
      : "oklch(0.28 0.04 70)"
    : isTram
      ? "var(--primary-foreground)"
      : "var(--bus-foreground)"
  const border = outlined ? lineColor : "#ffffff"
  const base = `position:absolute;left:0;top:0;transform:translate(-50%,-50%);display:inline-flex;align-items:center;justify-content:center;background:${background};color:${color};border:2px solid ${border};box-shadow:0 2px 6px rgba(0,0,0,0.35);font-weight:700;line-height:1;white-space:nowrap;`
  // With a terminus: a two-line box, line number on top and the terminus below it.
  const html = label
    ? `<span style="${base}flex-direction:column;gap:2px;min-width:30px;padding:3px 5px;border-radius:6px;"><span style="font-size:12px;font-variant-numeric:tabular-nums;">${escapeHtml(line)}</span><span style="font-size:9px;font-weight:600;letter-spacing:.02em;">${escapeHtml(label)}</span></span>`
    : `<span style="${base}min-width:28px;height:22px;padding:0 7px;border-radius:9999px;font-size:11px;font-variant-numeric:tabular-nums;">${escapeHtml(line)}</span>`

  const icon = divIcon({
    className: "transit-vehicle-marker",
    // Zero-size anchor with a centred child, so labels of any width stay centred on the position.
    html,
    iconSize: [0, 0],
    iconAnchor: [0, 0],
    popupAnchor: [0, label ? -20 : -12],
    tooltipAnchor: [0, label ? -20 : -12],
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
  showVehicleHeadsigns = false,
  activeVehicleDirection = null,
  onSelectVehicleDirection,
}: {
  stops: StopDto[]
  highlightedStopId: string | null
  onSelectStop: (stopId: string) => void
  onDeselectStop?: () => void
  shapes: RouteShapeDto[]
  route: RouteDto | null
  vehicles?: VehicleDto[]
  /** Show the terminus on the markers themselves (sensible when only one line is shown). */
  showVehicleHeadsigns?: boolean
  /** Dim vehicles travelling in the other direction of the line. */
  activeVehicleDirection?: number | null
  /** Called when a dimmed vehicle (the other direction) is clicked. */
  onSelectVehicleDirection?: (directionId: number) => void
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
      {vehicles.map((vehicle) => {
        const dimmed =
          activeVehicleDirection != null &&
          vehicle.directionId != null &&
          vehicle.directionId !== activeVehicleDirection
        const title = vehicle.headsign
          ? `${vehicle.line} → ${vehicle.headsign}`
          : `Linia ${vehicle.line}`
        return (
          <Marker
            key={vehicle.courseId}
            position={[vehicle.lat, vehicle.lon]}
            icon={getVehicleIcon(
              vehicle.line,
              vehicle.vehicleType,
              vehicle.directionId,
              showVehicleHeadsigns ? vehicle.headsign : null
            )}
            opacity={dimmed ? 0.35 : 1}
            eventHandlers={
              dimmed && onSelectVehicleDirection
                ? {
                    click: () =>
                      onSelectVehicleDirection(vehicle.directionId as number),
                  }
                : undefined
            }
            zIndexOffset={dimmed ? 300 : 500}
          >
            <Tooltip direction="top">{title}</Tooltip>
            <Popup>
              <p className="m-0 text-sm font-medium">{title}</p>
              <p className="m-0 text-xs text-muted-foreground tabular-nums">
                {vehicle.vehicleType === "TRAM" ? "Tramwaj" : "Autobus"} · kurs
                #{vehicle.courseId}
              </p>
              <p className="m-0 text-xs text-muted-foreground tabular-nums">
                {vehicle.headsign
                  ? null
                  : "Kierunek jazdy jeszcze nieustalony · "}
                {vehicle.updatedAt
                  ? `aktualizacja ${formatTime(vehicle.updatedAt)}`
                  : ""}
              </p>
            </Popup>
          </Marker>
        )
      })}
    </MapContainer>
  )
}
