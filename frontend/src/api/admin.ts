import {
  requestJson,
  type TicketTypeDto,
  type UserRole,
} from "@/api/account"

export type AdminUserDto = {
  id: string
  email: string
  role: UserRole
  balanceCents: number
}

export type SaveTicketTypePayload = {
  name: string
  priceCents: number
  validityMinutes: number
  active: boolean
}

export async function apiFetchAdminUsers(
  signal?: AbortSignal
): Promise<AdminUserDto[]> {
  return requestJson<AdminUserDto[]>("/api/admin/users", { signal })
}

export async function apiCreateInspector(
  email: string,
  password: string
): Promise<AdminUserDto> {
  return requestJson<AdminUserDto>("/api/admin/users/inspector", {
    method: "POST",
    body: JSON.stringify({ email, password }),
  })
}

export async function apiUpdateUserRole(
  userId: string,
  role: "PASSENGER" | "INSPECTOR"
): Promise<AdminUserDto> {
  return requestJson<AdminUserDto>(
    `/api/admin/users/${encodeURIComponent(userId)}/role`,
    {
      method: "PATCH",
      body: JSON.stringify({ role }),
    }
  )
}

export async function apiFetchAdminTicketTypes(
  signal?: AbortSignal
): Promise<TicketTypeDto[]> {
  return requestJson<TicketTypeDto[]>("/api/admin/ticket-types", { signal })
}

export async function apiCreateTicketType(
  payload: SaveTicketTypePayload
): Promise<TicketTypeDto> {
  return requestJson<TicketTypeDto>("/api/admin/ticket-types", {
    method: "POST",
    body: JSON.stringify(payload),
  })
}

export async function apiUpdateTicketType(
  ticketTypeId: string,
  payload: SaveTicketTypePayload
): Promise<TicketTypeDto> {
  return requestJson<TicketTypeDto>(
    `/api/admin/ticket-types/${encodeURIComponent(ticketTypeId)}`,
    {
      method: "PUT",
      body: JSON.stringify(payload),
    }
  )
}
