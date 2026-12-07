import { requestJson, type PenaltyStatus } from "@/api/account"

export type InspectionDto = {
  id: string
  valid: boolean
  reason: string
  routeId: string | null
  routeShortName: string | null
  inspectedAt: string
  ticketCode: string | null
  ticketTypeName: string | null
  ticketRouteShortName: string | null
  passengerEmail: string | null
  validatedAt: string | null
  expiresAt: string | null
  hasPenalty: boolean
}

export type InspectorPenaltyDto = {
  id: string
  inspectionId: string
  penaltyNumber: string
  amountCents: number
  status: PenaltyStatus
  dueDate: string
  issuedAt: string
  routeShortName: string | null
  passengerEmail: string | null
  offenderFullName: string | null
  offenderDocumentId: string | null
}

export type IssuePenaltyPayload = {
  inspectionId: number | null
  routeId: string | null
  passengerEmail: string | null
  offenderFullName: string | null
  offenderDocumentId: string | null
  amountCents: number
  dueDays: number
}

export async function apiVerifyTicket(
  code: string,
  routeId: string
): Promise<InspectionDto> {
  return requestJson<InspectionDto>("/api/inspector/verify", {
    method: "POST",
    body: JSON.stringify({ code, routeId }),
  })
}

export async function apiFetchInspections(
  signal?: AbortSignal
): Promise<InspectionDto[]> {
  return requestJson<InspectionDto[]>("/api/inspector/inspections", { signal })
}

export async function apiFetchInspectorPenalties(
  signal?: AbortSignal
): Promise<InspectorPenaltyDto[]> {
  return requestJson<InspectorPenaltyDto[]>("/api/inspector/penalties", {
    signal,
  })
}

export async function apiIssuePenalty(
  payload: IssuePenaltyPayload
): Promise<InspectorPenaltyDto> {
  return requestJson<InspectorPenaltyDto>("/api/inspector/penalties", {
    method: "POST",
    body: JSON.stringify(payload),
  })
}

export async function apiCancelPenalty(
  penaltyId: string
): Promise<InspectorPenaltyDto> {
  return requestJson<InspectorPenaltyDto>(
    `/api/inspector/penalties/${encodeURIComponent(penaltyId)}/cancel`,
    { method: "POST" }
  )
}
