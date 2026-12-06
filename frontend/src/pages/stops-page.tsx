import {
  Fragment,
  useEffect,
  useLayoutEffect,
  useMemo,
  useRef,
  useState,
  type FormEvent,
  type UIEvent,
} from "react"
import { cn } from "cn"

import {
  DEPARTURES_NOW_CURSOR,
  fetchDepartures,
  fetchRoutesForStop,
  fetchStopsForRouteDirection,
  fetchTripStops,
  type DepartureDto,
  type DirectionOption,
  type StopRouteDto,
  type TripStopDto,
} from "@/api/network"
import { fetchRouteShapes, type RouteShapeDto } from "@/api/shapes"
import type { StopDto } from "@/api/stops"
import { fetchVehicles, type VehicleDto } from "@/api/vehicles"
import { TransitMap } from "@/components/transit-map"
import { Button } from "@/components/ui/button"
import { Input, NativeSelect } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { formatRemaining, formatWeekday } from "@/lib/format"
import { normalizeQuery } from "@/lib/normalize"
import { useAccount } from "@/state/account"
import { useRoutes } from "@/state/routes"
import { useStops } from "@/state/stops"

type KeyedState<T> = {
  key: string
  items: T[]
  error: string | null
}

function emptyKeyed<T>(): KeyedState<T> {
  return { key: "", items: [], error: null }
}

type DeparturesState = KeyedState<DepartureDto> & {
  hasEarlier: boolean
  hasLater: boolean
}

function emptyDepartures(): DeparturesState {
  return { ...emptyKeyed<DepartureDto>(), hasEarlier: false, hasLater: false }
}

type PagingDirection = "earlier" | "later"

type PagingState = {
  key: string
  direction: PagingDirection | null
  error: string | null
}

/** First page shown after picking a stop. */
const DEPARTURES_INITIAL_LIMIT = 20
/** Departures fetched per explicit scroll past the top/bottom of the list. */
const DEPARTURES_PAGE_SIZE = 15
/** Distance from the bottom edge (px) that triggers loading later departures. */
const DEPARTURES_BOTTOM_EDGE_PX = 48

function formatMinutesUntil(minutesUntil: number) {
  if (minutesUntil === 0) {
    return "teraz"
  }
  const minutes = Math.abs(minutesUntil)
  const days = Math.floor(minutes / 1440)
  const text =
    days >= 1
      ? days === 1
        ? "1 dzień"
        : `${days} dni`
      : formatRemaining(minutes * 60_000)
  return minutesUntil < 0 ? `${text} temu` : `za ${text}`
}

function localDayKey(date: Date) {
  const pad = (value: number) => String(value).padStart(2, "0")
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
}

/** Local calendar day ("YYYY-MM-DD") of a departure. */
function departureDay(item: DepartureDto) {
  return item.departureAt.slice(0, 10)
}

function parseLocalDate(day: string) {
  const [year, month, date] = day.split("-").map(Number)
  return new Date(year, month - 1, date)
}

/** "Dziś · sobota, 6 grudnia", "Jutro · …", or just "poniedziałek, 8 grudnia". */
function formatDayLabel(day: string) {
  const date = parseLocalDate(day)
  const today = new Date()
  today.setHours(0, 0, 0, 0)
  const offset = Math.round((date.getTime() - today.getTime()) / 86_400_000)
  const label = formatWeekday(date)
  const relative =
    offset === 0
      ? "Dziś"
      : offset === 1
        ? "Jutro"
        : offset === -1
          ? "Wczoraj"
          : null
  return relative
    ? `${relative} · ${label}`
    : label.charAt(0).toUpperCase() + label.slice(1)
}

function formatVehicleCount(count: number) {
  if (count === 1) {
    return "1 pojazd"
  }
  const mod10 = count % 10
  const mod100 = count % 100
  if (mod10 >= 2 && mod10 <= 4 && (mod100 < 12 || mod100 > 14)) {
    return `${count} pojazdy`
  }
  return `${count} pojazdów`
}

const VEHICLE_POLL_INTERVAL_MS = 10_000

export function StopsPage() {
  const { favoriteStopIds, toggleFavorite, search } = useAccount()
  const { routes } = useRoutes()
  const { stops, loading, error, stopById } = useStops()

  const [query, setQuery] = useState("")
  const [selectedStopId, setSelectedStopId] = useState<string | null>(null)
  const [selectedRouteId, setSelectedRouteId] = useState("")
  const [directionId, setDirectionId] = useState<number | null>(null)
  const [selectedTrip, setSelectedTrip] = useState<DepartureDto | null>(null)

  const [stopRoutesState, setStopRoutesState] =
    useState<KeyedState<StopRouteDto>>(emptyKeyed)
  const [shapesState, setShapesState] =
    useState<KeyedState<RouteShapeDto>>(emptyKeyed)
  const [routeStopsState, setRouteStopsState] =
    useState<KeyedState<StopDto>>(emptyKeyed)
  const [departuresState, setDeparturesState] =
    useState<DeparturesState>(emptyDepartures)
  const [pagingState, setPagingState] = useState<PagingState>({
    key: "",
    direction: null,
    error: null,
  })
  const pagingControllerRef = useRef<AbortController | null>(null)
  const departuresListRef = useRef<HTMLDivElement | null>(null)
  const prependAnchorRef = useRef<{
    scrollHeight: number
    scrollTop: number
  } | null>(null)
  const positionedListKeyRef = useRef("")
  const [tripStopsState, setTripStopsState] =
    useState<KeyedState<TripStopDto>>(emptyKeyed)
  const [vehiclesState, setVehiclesState] =
    useState<KeyedState<VehicleDto>>(emptyKeyed)

  const selectedStop = selectedStopId ? stopById(selectedStopId) : undefined

  const stopRoutes = useMemo(
    () =>
      selectedStopId && stopRoutesState.key === selectedStopId
        ? stopRoutesState.items
        : [],
    [selectedStopId, stopRoutesState]
  )

  const effectiveRouteId = selectedTrip ? selectedTrip.routeId : selectedRouteId

  const allShapes = useMemo(
    () =>
      effectiveRouteId && shapesState.key === effectiveRouteId
        ? shapesState.items
        : [],
    [effectiveRouteId, shapesState]
  )

  const selectedRoute =
    routes.find((route) => route.id === selectedRouteId) ??
    stopRoutes.find((route) => route.id === selectedRouteId) ??
    null

  const effectiveRoute =
    routes.find((route) => route.id === effectiveRouteId) ??
    stopRoutes.find((route) => route.id === effectiveRouteId) ??
    (selectedTrip
      ? {
          id: selectedTrip.routeId,
          shortName: selectedTrip.routeShortName,
          longName: selectedTrip.headsign,
          vehicleType: selectedTrip.vehicleType,
        }
      : null)

  const directions: DirectionOption[] = useMemo(() => {
    if (!selectedRouteId) {
      return []
    }
    // Directions serving the selected stop come first; the rest of the line's directions are
    // appended so the map can always be switched to either direction.
    const fromStop =
      stopRoutes.find((route) => route.id === selectedRouteId)?.directions ?? []
    const fromShapes =
      effectiveRouteId === selectedRouteId
        ? allShapes.map((shape) => ({
            directionId: shape.directionId,
            headsign: shape.headsign ?? `Kierunek ${shape.directionId}`,
          }))
        : []
    return [
      ...fromStop,
      ...fromShapes.filter(
        (shape) =>
          !fromStop.some((dir) => dir.directionId === shape.directionId)
      ),
    ]
  }, [allShapes, effectiveRouteId, selectedRouteId, stopRoutes])

  const activeDirection =
    directionId != null &&
    (directions.length === 0 ||
      directions.some((dir) => dir.directionId === directionId))
      ? directionId
      : directions[0]?.directionId != null
        ? directions[0].directionId
        : null

  const effectiveDirection = selectedTrip
    ? selectedTrip.directionId
    : activeDirection

  const routeStopsKey =
    selectedRouteId && activeDirection != null
      ? `${selectedRouteId}:${activeDirection}`
      : ""

  const routeStops = useMemo(
    () =>
      routeStopsKey && routeStopsState.key === routeStopsKey
        ? routeStopsState.items
        : [],
    [routeStopsKey, routeStopsState]
  )

  const departuresKey = useMemo(() => {
    if (!selectedStopId) {
      return ""
    }
    if (selectedRouteId && activeDirection != null) {
      return `${selectedStopId}|${selectedRouteId}|${activeDirection}`
    }
    if (selectedRouteId) {
      return `${selectedStopId}|${selectedRouteId}|all`
    }
    return `${selectedStopId}|all`
  }, [activeDirection, selectedRouteId, selectedStopId])

  const departures = useMemo(
    () =>
      departuresKey && departuresState.key === departuresKey
        ? departuresState.items
        : [],
    [departuresKey, departuresState]
  )

  const departuresLoaded =
    Boolean(departuresKey) && departuresState.key === departuresKey
  const pagingDirection =
    pagingState.key === departuresKey ? pagingState.direction : null
  const pagingError =
    pagingState.key === departuresKey ? pagingState.error : null
  const firstUpcomingIndex = departures.findIndex(
    (item) => item.minutesUntil >= 0
  )
  const todayKey = localDayKey(new Date())

  const selectedTripKey = selectedTrip
    ? `${selectedTrip.tripId}|${selectedTrip.serviceDate}`
    : ""

  const tripStops = useMemo(
    () =>
      selectedTripKey && tripStopsState.key === selectedTripKey
        ? tripStopsState.items
        : [],
    [selectedTripKey, tripStopsState]
  )

  const vehiclesKey = effectiveRouteId
    ? `route:${effectiveRouteId}`
    : selectedStopId
      ? `stop:${selectedStopId}`
      : ""

  const vehicles = useMemo(
    () =>
      vehiclesKey && vehiclesState.key === vehiclesKey
        ? vehiclesState.items
        : [],
    [vehiclesKey, vehiclesState]
  )

  /** Vehicles of a single line are shown: label markers with their terminus and add a legend. */
  const singleLineVehicles = vehiclesKey.startsWith("route:")

  const vehicleLegend = useMemo(() => {
    if (!singleLineVehicles) {
      return []
    }
    return [0, 1]
      .map((directionId) => {
        const inDirection = vehicles.filter(
          (vehicle) => vehicle.directionId === directionId
        )
        return {
          directionId,
          headsign:
            inDirection.find((vehicle) => vehicle.headsign)?.headsign ??
            `Kierunek ${directionId}`,
          count: inDirection.length,
        }
      })
      .filter((entry) => entry.count > 0)
  }, [singleLineVehicles, vehicles])

  const vehiclesLoading =
    Boolean(vehiclesKey) && vehiclesState.key !== vehiclesKey

  const tripStopsLoading =
    Boolean(selectedTripKey) && tripStopsState.key !== selectedTripKey

  const busy =
    (Boolean(selectedStopId) && stopRoutesState.key !== selectedStopId) ||
    (Boolean(effectiveRouteId) && shapesState.key !== effectiveRouteId) ||
    (Boolean(departuresKey) && departuresState.key !== departuresKey) ||
    tripStopsLoading

  const panelError =
    (selectedStopId && stopRoutesState.key === selectedStopId
      ? stopRoutesState.error
      : null) ??
    (effectiveRouteId && shapesState.key === effectiveRouteId
      ? shapesState.error
      : null) ??
    (routeStopsKey && routeStopsState.key === routeStopsKey
      ? routeStopsState.error
      : null) ??
    (departuresKey && departuresState.key === departuresKey
      ? departuresState.error
      : null) ??
    (selectedTripKey && tripStopsState.key === selectedTripKey
      ? tripStopsState.error
      : null)

  const visibleShapes = useMemo(() => {
    if (effectiveDirection == null) {
      return []
    }
    return allShapes.filter((shape) => shape.directionId === effectiveDirection)
  }, [allShapes, effectiveDirection])

  const needle = normalizeQuery(query.trim())
  const matchedStops = useMemo(() => {
    if (!needle) {
      return []
    }
    return stops
      .filter((stop) => normalizeQuery(stop.name).includes(needle))
      .slice(0, 40)
  }, [needle, stops])

  const mapStops = useMemo(() => {
    if (selectedTrip && tripStops.length > 0) {
      return tripStops.map((stop) => ({
        id: stop.stopId,
        name: stop.stopName,
        lat: stop.lat,
        lon: stop.lon,
      }))
    }
    if (selectedRouteId && activeDirection != null && routeStops.length > 0) {
      return routeStops
    }
    return stops
  }, [
    activeDirection,
    routeStops,
    selectedRouteId,
    selectedTrip,
    stops,
    tripStops,
  ])

  useEffect(() => {
    if (!selectedStopId) {
      return
    }
    const controller = new AbortController()
    fetchRoutesForStop(selectedStopId, controller.signal)
      .then((items) => {
        setStopRoutesState({ key: selectedStopId, items, error: null })
      })
      .catch((err: unknown) => {
        if (controller.signal.aborted) {
          return
        }
        setStopRoutesState({
          key: selectedStopId,
          items: [],
          error: err instanceof Error ? err.message : "Błąd pobierania linii",
        })
      })
    return () => controller.abort()
  }, [selectedStopId])

  useEffect(() => {
    if (!effectiveRouteId) {
      return
    }
    const controller = new AbortController()
    fetchRouteShapes(effectiveRouteId, controller.signal)
      .then((items) => {
        setShapesState({ key: effectiveRouteId, items, error: null })
      })
      .catch((err: unknown) => {
        if (controller.signal.aborted) {
          return
        }
        setShapesState({
          key: effectiveRouteId,
          items: [],
          error:
            err instanceof Error ? err.message : "Błąd pobierania przebiegu",
        })
      })
    return () => controller.abort()
  }, [effectiveRouteId])

  useEffect(() => {
    if (!selectedRouteId || activeDirection == null || !routeStopsKey) {
      return
    }
    const controller = new AbortController()
    fetchStopsForRouteDirection(
      selectedRouteId,
      activeDirection,
      controller.signal
    )
      .then((items) => {
        setRouteStopsState({ key: routeStopsKey, items, error: null })
      })
      .catch((err: unknown) => {
        if (controller.signal.aborted) {
          return
        }
        setRouteStopsState({
          key: routeStopsKey,
          items: [],
          error: err instanceof Error ? err.message : "Błąd przystanków linii",
        })
      })
    return () => controller.abort()
  }, [activeDirection, routeStopsKey, selectedRouteId])

  useEffect(() => {
    if (!selectedStopId || !departuresKey) {
      return
    }
    const controller = new AbortController()
    fetchDepartures(
      selectedStopId,
      {
        routeId: selectedRouteId || undefined,
        directionId: activeDirection,
        limit: DEPARTURES_INITIAL_LIMIT,
      },
      controller.signal
    )
      .then((items) => {
        setDeparturesState({
          key: departuresKey,
          items,
          error: null,
          // Earlier departures today are unknown until the user asks for them.
          hasEarlier: true,
          hasLater: items.length >= DEPARTURES_INITIAL_LIMIT,
        })
      })
      .catch((err: unknown) => {
        if (controller.signal.aborted) {
          return
        }
        setDeparturesState({
          ...emptyDepartures(),
          key: departuresKey,
          error:
            err instanceof Error ? err.message : "Błąd pobierania odjazdów",
        })
      })
    return () => {
      controller.abort()
      // Drop any in-flight page of the previous stop/route/direction.
      pagingControllerRef.current?.abort()
      pagingControllerRef.current = null
      prependAnchorRef.current = null
    }
  }, [activeDirection, departuresKey, selectedRouteId, selectedStopId])

  // Keep the viewport steady when earlier departures are prepended, and on a
  // fresh list scroll past the "earlier" hint so the next departure is on top.
  useLayoutEffect(() => {
    const list = departuresListRef.current
    if (!list) {
      positionedListKeyRef.current = ""
      return
    }
    const anchor = prependAnchorRef.current
    if (anchor) {
      prependAnchorRef.current = null
      list.scrollTop =
        anchor.scrollTop + (list.scrollHeight - anchor.scrollHeight)
      return
    }
    if (positionedListKeyRef.current !== departuresKey) {
      positionedListKeyRef.current = departuresKey
      const now = list.querySelector<HTMLElement>("[data-departures-now]")
      // Leave room for the sticky day header that covers the top of the list.
      const header = list.querySelector<HTMLElement>("[data-day-header]")
      list.scrollTop = Math.max(
        0,
        (now?.offsetTop ?? 0) - (header?.offsetHeight ?? 0)
      )
    }
  }, [departures, departuresKey, selectedTrip])

  function loadMoreDepartures(direction: PagingDirection) {
    if (!selectedStopId || !departuresLoaded || pagingControllerRef.current) {
      return
    }
    const { items, hasEarlier, hasLater } = departuresState
    if (direction === "earlier" ? !hasEarlier : !hasLater) {
      return
    }
    const key = departuresKey
    const controller = new AbortController()
    pagingControllerRef.current = controller
    setPagingState({ key, direction, error: null })

    fetchDepartures(
      selectedStopId,
      {
        routeId: selectedRouteId || undefined,
        directionId: activeDirection,
        limit: DEPARTURES_PAGE_SIZE,
        ...(direction === "earlier"
          ? { before: items[0]?.cursor ?? DEPARTURES_NOW_CURSOR }
          : { after: items.at(-1)?.cursor ?? DEPARTURES_NOW_CURSOR }),
      },
      controller.signal
    )
      .then((page) => {
        const list = departuresListRef.current
        if (direction === "earlier" && list && page.length > 0) {
          prependAnchorRef.current = {
            scrollHeight: list.scrollHeight,
            scrollTop: list.scrollTop,
          }
        }
        const exhausted = page.length < DEPARTURES_PAGE_SIZE
        setDeparturesState((current) => {
          if (current.key !== key) {
            return current
          }
          const seen = new Set(current.items.map((item) => item.cursor))
          const fresh = page.filter((item) => !seen.has(item.cursor))
          return direction === "earlier"
            ? {
                ...current,
                items: [...fresh, ...current.items],
                hasEarlier: !exhausted,
              }
            : {
                ...current,
                items: [...current.items, ...fresh],
                hasLater: !exhausted,
              }
        })
        setPagingState({ key, direction: null, error: null })
      })
      .catch((err: unknown) => {
        if (controller.signal.aborted) {
          return
        }
        setPagingState({
          key,
          direction: null,
          error:
            err instanceof Error ? err.message : "Błąd pobierania odjazdów",
        })
      })
      .finally(() => {
        if (pagingControllerRef.current === controller) {
          pagingControllerRef.current = null
        }
      })
  }

  function onDeparturesScroll(event: UIEvent<HTMLDivElement>) {
    const list = event.currentTarget
    // Earlier departures load only once the user explicitly scrolls all the
    // way up past the hint row; later ones load just before the bottom edge.
    if (list.scrollTop <= 0) {
      loadMoreDepartures("earlier")
    } else if (
      list.scrollHeight - list.scrollTop - list.clientHeight <=
      DEPARTURES_BOTTOM_EDGE_PX
    ) {
      loadMoreDepartures("later")
    }
  }

  useEffect(() => {
    if (!selectedTrip) {
      return
    }
    const { tripId, serviceDate } = selectedTrip
    const key = `${tripId}|${serviceDate}`
    const controller = new AbortController()
    fetchTripStops(tripId, serviceDate, controller.signal)
      .then((items) => {
        setTripStopsState({ key, items, error: null })
      })
      .catch((err: unknown) => {
        if (controller.signal.aborted) {
          return
        }
        setTripStopsState({
          key,
          items: [],
          error:
            err instanceof Error
              ? err.message
              : "Błąd pobierania przystanków przejazdu",
        })
      })
    return () => controller.abort()
  }, [selectedTrip])

  useEffect(() => {
    if (!vehiclesKey) {
      return
    }
    const options = effectiveRouteId
      ? { routeId: effectiveRouteId }
      : { stopId: selectedStopId ?? undefined }

    let activeController: AbortController | null = null
    let cancelled = false

    const load = () => {
      activeController?.abort()
      const controller = new AbortController()
      activeController = controller
      fetchVehicles(options, controller.signal)
        .then((items) => {
          if (cancelled) {
            return
          }
          setVehiclesState({ key: vehiclesKey, items, error: null })
        })
        .catch((err: unknown) => {
          if (cancelled || controller.signal.aborted) {
            return
          }
          setVehiclesState((current) => ({
            key: vehiclesKey,
            items: current.key === vehiclesKey ? current.items : [],
            error:
              err instanceof Error
                ? err.message
                : "Błąd pobierania pozycji pojazdów",
          }))
        })
    }

    load()
    const timer = window.setInterval(load, VEHICLE_POLL_INTERVAL_MS)

    return () => {
      cancelled = true
      window.clearInterval(timer)
      activeController?.abort()
    }
  }, [effectiveRouteId, selectedStopId, vehiclesKey])

  function onSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const trimmed = query.trim()
    search(trimmed)
    const match = stops.find((stop) =>
      normalizeQuery(stop.name).includes(normalizeQuery(trimmed))
    )
    if (match) {
      setSelectedTrip(null)
      setSelectedStopId(match.id)
    }
  }

  function selectRoute(routeId: string) {
    setSelectedTrip(null)
    setSelectedRouteId(routeId)
    if (!routeId) {
      setDirectionId(null)
      return
    }
    const fromStop = stopRoutes.find((route) => route.id === routeId)
    setDirectionId(fromStop?.directions[0]?.directionId ?? null)
  }

  function toggleRoute(routeId: string) {
    if (selectedRouteId === routeId) {
      selectRoute("")
      return
    }
    selectRoute(routeId)
  }

  function onPickStop(stopId: string) {
    setSelectedTrip(null)
    setSelectedStopId((current) => (current === stopId ? null : stopId))
  }

  function onDeselectStop() {
    setSelectedTrip(null)
    setSelectedStopId(null)
  }

  /** Clicking a live vehicle of the other direction switches the line view to that direction. */
  function onSelectVehicleDirection(nextDirectionId: number) {
    if (selectedTrip && !selectedRouteId) {
      setSelectedRouteId(selectedTrip.routeId)
    }
    onSelectDirection(nextDirectionId)
  }

  function onSelectDirection(nextDirectionId: number) {
    setSelectedTrip(null)
    setDirectionId(nextDirectionId)
  }

  return (
    <div className="lg:grid lg:h-[calc(100svh-6.75rem)] lg:grid-cols-12 lg:overflow-hidden">
      <section className="flex flex-col border-b lg:col-span-4 lg:h-full lg:min-h-0 lg:overflow-y-auto lg:border-r lg:border-b-0">
        <form
          className="flex flex-col gap-3 border-b px-4 py-4 lg:px-5"
          onSubmit={onSubmit}
        >
          <div>
            <h1 className="text-lg font-medium">Mapa sieci</h1>
            <p className="mt-1 text-sm text-muted-foreground">
              Wybierz przystanek albo linię. Po wyborze linii widać tylko
              przystanki wybranego kierunku.
            </p>
          </div>

          <div className="flex flex-col gap-2">
            <Label htmlFor="stop-query">Przystanek</Label>
            <Input
              id="stop-query"
              value={query}
              onChange={(event) => setQuery(event.target.value)}
              placeholder="Plac Grunwaldzki"
            />
          </div>

          <div className="flex flex-col gap-2">
            <div className="flex items-center justify-between gap-2">
              <Label htmlFor="route-pick">Linia</Label>
              {selectedRouteId ? (
                <button
                  type="button"
                  className="text-xs text-muted-foreground underline-offset-2 hover:text-foreground hover:underline focus-visible:ring-2 focus-visible:ring-ring focus-visible:outline-none"
                  onClick={() => selectRoute("")}
                >
                  Wszystkie linie
                </button>
              ) : null}
            </div>
            <NativeSelect
              id="route-pick"
              value={selectedRouteId}
              onChange={(event) => selectRoute(event.target.value)}
            >
              <option value="">Wszystkie linie</option>
              {routes.map((route) => (
                <option key={route.id} value={route.id}>
                  {route.shortName} · {route.longName}
                </option>
              ))}
            </NativeSelect>
          </div>

          <Button type="submit" className="h-10">
            Szukaj przystanku
          </Button>

          {loading || busy ? (
            <p className="text-sm text-muted-foreground">Ładowanie danych…</p>
          ) : null}
          {error ? <p className="text-sm text-destructive">{error}</p> : null}
          {panelError ? (
            <p className="text-sm text-destructive">{panelError}</p>
          ) : null}
        </form>

        {matchedStops.length > 0 ? (
          <ul className="max-h-40 shrink-0 overflow-y-auto border-b">
            {matchedStops.map((stop) => (
              <li key={stop.id}>
                <button
                  type="button"
                  className={cn(
                    "flex w-full items-baseline justify-between gap-3 px-4 py-2.5 text-left text-sm hover:bg-muted focus-visible:ring-2 focus-visible:ring-ring focus-visible:outline-none lg:px-5",
                    selectedStopId === stop.id && "bg-muted"
                  )}
                  onClick={() => onPickStop(stop.id)}
                >
                  <span className="font-medium">{stop.name}</span>
                </button>
              </li>
            ))}
          </ul>
        ) : null}

        <div className="space-y-5 px-4 py-4 lg:px-5">
          {favoriteStopIds.length > 0 ? (
            <div>
              <h2 className="text-sm font-medium">Ulubione</h2>
              <ul className="mt-2">
                {favoriteStopIds.map((id) => {
                  const stop = stopById(id)
                  if (!stop) {
                    return null
                  }
                  return (
                    <li key={id}>
                      <button
                        type="button"
                        className={cn(
                          "py-1 text-sm hover:underline focus-visible:ring-2 focus-visible:ring-ring focus-visible:outline-none",
                          selectedStopId === id && "font-medium"
                        )}
                        onClick={() => onPickStop(id)}
                      >
                        {stop.name}
                      </button>
                    </li>
                  )
                })}
              </ul>
            </div>
          ) : null}

          {selectedStop ? (
            <div>
              <div className="flex items-start justify-between gap-3">
                <div className="min-w-0">
                  <h2 className="text-base font-medium">{selectedStop.name}</h2>
                  <p className="mt-1 text-sm text-muted-foreground tabular-nums">
                    {selectedStop.lat.toFixed(5)} N,{" "}
                    {selectedStop.lon.toFixed(5)} E
                  </p>
                </div>
                <Button
                  type="button"
                  variant="ghost"
                  size="sm"
                  className="shrink-0"
                  onClick={onDeselectStop}
                >
                  Odznacz
                </Button>
              </div>
              <Button
                type="button"
                variant="outline"
                className="mt-3 h-9"
                onClick={() => toggleFavorite(selectedStop.id)}
              >
                {favoriteStopIds.includes(selectedStop.id)
                  ? "Usuń z ulubionych"
                  : "Dodaj do ulubionych"}
              </Button>
            </div>
          ) : (
            <p className="text-sm text-muted-foreground">
              Kliknij przystanek na mapie albo wyszukaj nazwę.
            </p>
          )}

          {!selectedTrip && selectedRouteId && directions.length > 0 ? (
            <div>
              <h3 className="text-sm font-medium">Kierunek</h3>
              <div className="mt-2 flex flex-col gap-1">
                {directions.map((direction) => (
                  <Button
                    key={direction.directionId}
                    type="button"
                    variant={
                      activeDirection === direction.directionId
                        ? "default"
                        : "outline"
                    }
                    className="h-9 justify-start"
                    onClick={() => onSelectDirection(direction.directionId)}
                  >
                    {direction.headsign}
                  </Button>
                ))}
              </div>
            </div>
          ) : null}

          {selectedStop && selectedTrip ? (
            <div>
              <div className="flex items-start justify-between gap-3">
                <div className="flex min-w-0 items-center gap-2.5">
                  <span
                    className={cn(
                      "inline-grid min-w-8 shrink-0 place-items-center px-1.5 py-0.5 text-xs font-medium tabular-nums",
                      selectedTrip.vehicleType === "TRAM"
                        ? "bg-tram text-primary-foreground"
                        : "bg-bus text-bus-foreground"
                    )}
                  >
                    {selectedTrip.routeShortName}
                  </span>
                  <div className="min-w-0">
                    <h3 className="truncate text-sm font-medium">
                      {selectedTrip.headsign || "Przebieg przejazdu"}
                    </h3>
                    <p className="text-xs text-muted-foreground tabular-nums">
                      Odjazd{" "}
                      {departureDay(selectedTrip) !== todayKey
                        ? `${formatDayLabel(departureDay(selectedTrip))}, `
                        : ""}
                      {selectedTrip.departureTime} (
                      {formatMinutesUntil(selectedTrip.minutesUntil)})
                    </p>
                  </div>
                </div>
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  className="shrink-0"
                  onClick={() => setSelectedTrip(null)}
                >
                  Wróć
                </Button>
              </div>

              {tripStopsLoading ? (
                <p className="mt-3 text-sm text-muted-foreground">
                  Pobieranie przystanków przejazdu…
                </p>
              ) : tripStops.length === 0 ? (
                <p className="mt-3 text-sm text-muted-foreground">
                  Brak danych o przystankach dla tego przejazdu.
                </p>
              ) : (
                <ol className="mt-3 divide-y border-y">
                  {tripStops.map((stop, index) => {
                    const isCurrent = stop.stopId === selectedStopId
                    const isPast = stop.minutesUntil < 0
                    return (
                      <li
                        key={`${stop.stopSequence}-${stop.stopId}`}
                        className={cn(
                          "flex items-center justify-between gap-3 px-2 py-2 text-sm",
                          isCurrent && "bg-muted",
                          isPast && !isCurrent && "text-muted-foreground"
                        )}
                      >
                        <div className="flex min-w-0 items-center gap-2.5">
                          <span className="w-5 shrink-0 text-right text-xs text-muted-foreground tabular-nums">
                            {index + 1}.
                          </span>
                          <div className="min-w-0">
                            <p
                              className={cn(
                                "truncate",
                                isCurrent ? "font-semibold" : "font-medium"
                              )}
                            >
                              {stop.stopName}
                            </p>
                            <p className="text-xs text-muted-foreground tabular-nums">
                              {stop.arrivalTime}
                              {isCurrent ? " · wybrany przystanek" : ""}
                            </p>
                          </div>
                        </div>
                        <p
                          className={cn(
                            "shrink-0 tabular-nums",
                            isCurrent
                              ? "font-semibold text-primary"
                              : isPast
                                ? "text-xs text-muted-foreground"
                                : "font-medium"
                          )}
                        >
                          {formatMinutesUntil(stop.minutesUntil)}
                        </p>
                      </li>
                    )
                  })}
                </ol>
              )}
            </div>
          ) : selectedStop ? (
            <div>
              <div className="flex items-baseline justify-between gap-2">
                <h3 className="text-sm font-medium">
                  {selectedRoute
                    ? `Odjazdy · linia ${selectedRoute.shortName}`
                    : "Najbliższe odjazdy · wszystkie linie"}
                </h3>
                {selectedRoute ? (
                  <button
                    type="button"
                    className="text-xs text-muted-foreground underline-offset-2 hover:text-foreground hover:underline focus-visible:ring-2 focus-visible:ring-ring focus-visible:outline-none"
                    onClick={() => selectRoute("")}
                  >
                    Wszystkie linie
                  </button>
                ) : null}
              </div>

              {!departuresLoaded ? (
                <p className="mt-2 text-sm text-muted-foreground">
                  {busy ? "Pobieranie odjazdów…" : null}
                </p>
              ) : (
                <>
                  <p className="mt-1 text-xs text-muted-foreground">
                    Kliknij odjazd, aby zobaczyć kolejne przystanki i czasy
                    przyjazdu. Przewiń w górę po wcześniejsze odjazdy, w dół po
                    późniejsze (do 7 dni w każdą stronę).
                  </p>
                  <div
                    ref={departuresListRef}
                    className="relative mt-2 max-h-[min(34rem,65svh)] overflow-y-auto overscroll-contain border-y"
                    onScroll={onDeparturesScroll}
                  >
                    <DeparturesEdge
                      position="top"
                      loading={pagingDirection === "earlier"}
                      hasMore={departuresState.hasEarlier}
                      error={pagingDirection === null ? pagingError : null}
                      onLoad={() => loadMoreDepartures("earlier")}
                    />
                    {departures.length === 0 ? (
                      <p
                        data-departures-now
                        className="border-t px-1.5 py-3 text-sm text-muted-foreground"
                      >
                        {selectedRoute
                          ? "Brak kolejnych zaplanowanych odjazdów w tym kierunku w dostępnym rozkładzie."
                          : "Brak kolejnych zaplanowanych odjazdów z tego przystanku w dostępnym rozkładzie."}
                      </p>
                    ) : (
                      <ul className="divide-y border-t">
                        {departures.map((item, index) => {
                          const isTram = item.vehicleType === "TRAM"
                          const isPast = item.minutesUntil < 0
                          const isFirstUpcoming = index === firstUpcomingIndex
                          const showNowDivider = isFirstUpcoming && index > 0
                          const day = departureDay(item)
                          const startsDay =
                            index === 0 ||
                            departureDay(departures[index - 1]) !== day
                          return (
                            <Fragment key={item.cursor}>
                              {startsDay ? (
                                <li
                                  data-day-header=""
                                  className="sticky top-0 z-10 border-b bg-muted px-1.5 py-1 text-xs font-medium text-muted-foreground"
                                >
                                  {formatDayLabel(day)}
                                </li>
                              ) : null}
                              <li
                                data-departures-now={
                                  isFirstUpcoming ? "" : undefined
                                }
                              >
                                {showNowDivider ? (
                                  <div className="flex items-center gap-2 bg-muted/60 px-1.5 py-1 text-[11px] font-medium tracking-wide text-muted-foreground uppercase">
                                    <span className="h-px flex-1 bg-border" />
                                    Teraz
                                    <span className="h-px flex-1 bg-border" />
                                  </div>
                                ) : null}
                                <button
                                  type="button"
                                  className={cn(
                                    "flex w-full items-center justify-between gap-3 px-1.5 py-2 text-left text-sm transition-colors hover:bg-muted focus-visible:ring-2 focus-visible:ring-ring focus-visible:outline-none",
                                    isPast && "text-muted-foreground"
                                  )}
                                  onClick={() => setSelectedTrip(item)}
                                >
                                  <div className="flex min-w-0 items-center gap-2.5">
                                    {!selectedRoute ? (
                                      <span
                                        className={cn(
                                          "inline-grid min-w-8 shrink-0 place-items-center px-1.5 py-0.5 text-xs font-medium tabular-nums",
                                          isTram
                                            ? "bg-tram text-primary-foreground"
                                            : "bg-bus text-bus-foreground",
                                          isPast && "opacity-60"
                                        )}
                                      >
                                        {item.routeShortName}
                                      </span>
                                    ) : null}
                                    <div className="min-w-0">
                                      <p className="truncate font-medium">
                                        {item.headsign || "Bez kierunku"}
                                      </p>
                                      <p className="text-xs text-muted-foreground tabular-nums">
                                        {item.departureTime}
                                      </p>
                                    </div>
                                  </div>
                                  <p
                                    className={cn(
                                      "shrink-0 tabular-nums",
                                      isPast ? "text-xs" : "font-medium"
                                    )}
                                  >
                                    {formatMinutesUntil(item.minutesUntil)}
                                  </p>
                                </button>
                              </li>
                            </Fragment>
                          )
                        })}
                      </ul>
                    )}
                    <DeparturesEdge
                      position="bottom"
                      loading={pagingDirection === "later"}
                      hasMore={departuresState.hasLater}
                      error={null}
                      onLoad={() => loadMoreDepartures("later")}
                    />
                  </div>
                </>
              )}
            </div>
          ) : null}

          {!selectedTrip && selectedStop && stopRoutes.length > 0 ? (
            <div>
              <h3 className="text-sm font-medium">Linie na tym przystanku</h3>
              <ul className="mt-2 divide-y border-y">
                {stopRoutes.map((route) => (
                  <li key={route.id}>
                    <button
                      type="button"
                      className={cn(
                        "flex w-full items-baseline justify-between gap-3 py-2 text-left text-sm hover:bg-muted focus-visible:ring-2 focus-visible:ring-ring focus-visible:outline-none",
                        selectedRouteId === route.id && "bg-muted font-medium"
                      )}
                      onClick={() => toggleRoute(route.id)}
                    >
                      <span>
                        {route.shortName}{" "}
                        <span className="text-muted-foreground">
                          {route.vehicleType === "TRAM" ? "tramwaj" : "autobus"}
                        </span>
                      </span>
                      <span className="truncate text-xs text-muted-foreground">
                        {route.longName}
                      </span>
                    </button>
                  </li>
                ))}
              </ul>
            </div>
          ) : null}
        </div>
      </section>

      <section className="relative lg:col-span-8 lg:h-full">
        <div className="h-[28rem] lg:absolute lg:inset-0 lg:h-auto">
          <TransitMap
            stops={mapStops}
            highlightedStopId={selectedStopId}
            onSelectStop={onPickStop}
            onDeselectStop={onDeselectStop}
            shapes={visibleShapes}
            route={effectiveRoute}
            vehicles={vehicles}
            showVehicleHeadsigns={singleLineVehicles}
            activeVehicleDirection={
              singleLineVehicles ? effectiveDirection : null
            }
            onSelectVehicleDirection={onSelectVehicleDirection}
          />
        </div>
        {vehiclesKey ? (
          <div className="pointer-events-none absolute top-3 right-3 z-[400] flex max-w-[calc(100%-1.5rem)] flex-col gap-1 border bg-card/95 px-2.5 py-1.5 text-xs shadow-xs backdrop-blur-xs">
            <div className="flex items-center gap-2">
              <span
                className={cn(
                  "inline-block size-2 shrink-0 rounded-full",
                  vehicles.length > 0
                    ? "bg-emerald-500"
                    : "bg-muted-foreground/50"
                )}
              />
              <span className="font-medium tabular-nums">
                {vehiclesLoading
                  ? "Ładowanie pojazdów…"
                  : vehicles.length > 0
                    ? `Na żywo · ${formatVehicleCount(vehicles.length)}`
                    : "Brak aktywnych pojazdów"}
              </span>
            </div>
            {vehicleLegend.map((entry) => {
              const isTram = effectiveRoute?.vehicleType !== "BUS"
              return (
                <div
                  key={entry.directionId}
                  className={cn(
                    "flex min-w-0 items-center gap-2 tabular-nums",
                    effectiveDirection != null &&
                      effectiveDirection !== entry.directionId &&
                      "text-muted-foreground"
                  )}
                >
                  <span
                    aria-hidden
                    className={cn(
                      "inline-block h-3 w-5 shrink-0 rounded-full border-2",
                      entry.directionId === 1
                        ? cn("bg-white", isTram ? "border-tram" : "border-bus")
                        : isTram
                          ? "border-white bg-tram"
                          : "border-white bg-bus"
                    )}
                  />
                  <span className="truncate">
                    → {entry.headsign} ({entry.count})
                  </span>
                </div>
              )
            })}
          </div>
        ) : null}
      </section>
    </div>
  )
}

function DeparturesEdge({
  position,
  loading,
  hasMore,
  error,
  onLoad,
}: {
  position: "top" | "bottom"
  loading: boolean
  hasMore: boolean
  error: string | null
  onLoad: () => void
}) {
  const isTop = position === "top"
  return (
    <div
      className={cn(
        "flex min-h-9 items-center justify-center px-1.5 py-2 text-xs text-muted-foreground",
        !isTop && "border-t"
      )}
    >
      {loading ? (
        <span>
          {isTop ? "Wczytywanie wcześniejszych…" : "Wczytywanie późniejszych…"}
        </span>
      ) : error ? (
        <button
          type="button"
          className="text-destructive underline-offset-2 hover:underline focus-visible:ring-2 focus-visible:ring-ring focus-visible:outline-none"
          onClick={onLoad}
        >
          {error} · spróbuj ponownie
        </button>
      ) : hasMore ? (
        <button
          type="button"
          className="underline-offset-2 hover:text-foreground hover:underline focus-visible:ring-2 focus-visible:ring-ring focus-visible:outline-none"
          onClick={onLoad}
        >
          {isTop ? "↑ Wcześniejsze odjazdy" : "↓ Późniejsze odjazdy"}
        </button>
      ) : (
        <span>
          {isTop
            ? "Początek dostępnego rozkładu"
            : "Koniec dostępnego rozkładu"}
        </span>
      )}
    </div>
  )
}
