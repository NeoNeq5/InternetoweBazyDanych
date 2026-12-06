import type { VehicleType } from "@/api/routes"

export type VehicleDto = {
  courseId: number
  line: string
  routeId: string | null
  vehicleType: VehicleType
  lat: number
  lon: number
  /** Direction of travel on the line (0/1); null until it can be told from movement. */
  directionId: number | null
  /** Terminus the vehicle is heading to; null when the direction is unknown. */
  headsign: string | null
  updatedAt: string
}

export async function fetchVehicles(
  options?: {
    routeId?: string
    stopId?: string
  },
  signal?: AbortSignal
): Promise<VehicleDto[]> {
  const params = new URLSearchParams()
  if (options?.routeId) {
    params.set("routeId", options.routeId)
  } else if (options?.stopId) {
    params.set("stopId", options.stopId)
  }

  const query = params.toString()
  const url = query ? `/api/vehicles?${query}` : "/api/vehicles"
  const response = await fetch(url, { signal })
  if (!response.ok) {
    throw new Error(
      `Nie udało się pobrać pozycji pojazdów (${response.status})`
    )
  }
  return response.json()
}
