export type TicketTypeDto = {
  id: string
  name: string
  priceCents: number
  validityMinutes: number
  active: boolean
}

export type PurchasedTicketDto = {
  id: string
  ticketTypeId: string
  code: string
  pricePaidCents: number
  purchasedAt: string
  validatedAt: string | null
  expiresAt: string | null
  routeId: string | null
  routeShortName: string | null
}

export type TransactionType =
  | "TOP_UP"
  | "TICKET_PURCHASE"
  | "REFUND"
  | "PENALTY_PAYMENT"

export type WalletTransactionDto = {
  id: string
  type: TransactionType
  amountCents: number
  createdAt: string
  ticketId: string | null
  penaltyId: string | null
}

export type PenaltyStatus = "UNPAID" | "PAID" | "APPEALED" | "CANCELLED"

export type PenaltyDto = {
  id: string
  penaltyNumber: string
  amountCents: number
  status: PenaltyStatus
  dueDate: string
  issuedAt: string
  routeShortName: string
  validTicket: boolean
}

export type SearchEntryDto = {
  id: string
  query: string
  searchedAt: string
}

export type UserRole = "PASSENGER" | "INSPECTOR" | "ADMIN"

export type AccountStateDto = {
  email: string
  role: UserRole
  balanceCents: number
  ticketTypes: TicketTypeDto[]
  tickets: PurchasedTicketDto[]
  transactions: WalletTransactionDto[]
  penalties: PenaltyDto[]
  favoriteStopIds: string[]
  searches: SearchEntryDto[]
}

export type TopUpResponseDto = {
  balanceCents: number
  transaction: WalletTransactionDto
}

export type PurchaseTicketResponseDto = {
  balanceCents: number
  ticket: PurchasedTicketDto
  transaction: WalletTransactionDto
}

export type PayPenaltyResponseDto = {
  balanceCents: number
  penalty: PenaltyDto
  transaction: WalletTransactionDto
}

export class ApiError extends Error {
  status: number

  constructor(status: number, message: string) {
    super(message)
    this.name = "ApiError"
    this.status = status
  }
}

export async function requestJson<T>(
  url: string,
  init?: RequestInit
): Promise<T> {
  const response = await fetch(url, {
    credentials: "include",
    ...init,
    headers: {
      "Content-Type": "application/json",
      ...(init?.headers ?? {}),
    },
  })

  if (!response.ok) {
    let message = `Błąd serwera (${response.status}).`
    try {
      const data = (await response.json()) as { message?: string }
      if (data.message) {
        message = data.message
      }
    } catch {
      // Ignore non-JSON error body
    }
    throw new ApiError(response.status, message)
  }

  if (response.status === 204) {
    return undefined as T
  }
  return response.json() as Promise<T>
}

export async function apiLogin(email: string, password: string): Promise<void> {
  await requestJson("/api/auth/login", {
    method: "POST",
    body: JSON.stringify({ email, password }),
  })
}

export async function apiRegister(
  email: string,
  password: string
): Promise<void> {
  await requestJson("/api/auth/register", {
    method: "POST",
    body: JSON.stringify({ email, password }),
  })
}

export async function apiLogout(): Promise<void> {
  await requestJson("/api/auth/logout", {
    method: "POST",
  })
}

export async function apiFetchAccount(
  signal?: AbortSignal
): Promise<AccountStateDto> {
  return requestJson<AccountStateDto>("/api/account", { signal })
}

export async function apiTopUp(amountCents: number): Promise<TopUpResponseDto> {
  return requestJson<TopUpResponseDto>("/api/wallet/top-up", {
    method: "POST",
    body: JSON.stringify({ amountCents }),
  })
}

export async function apiPurchaseTicket(
  ticketTypeId: string
): Promise<PurchaseTicketResponseDto> {
  return requestJson<PurchaseTicketResponseDto>("/api/tickets/purchase", {
    method: "POST",
    body: JSON.stringify({ ticketTypeId: Number(ticketTypeId) }),
  })
}

export async function apiValidateTicket(
  ticketId: string,
  routeId: string
): Promise<PurchasedTicketDto> {
  return requestJson<PurchasedTicketDto>(
    `/api/tickets/${encodeURIComponent(ticketId)}/validate`,
    {
      method: "POST",
      body: JSON.stringify({ routeId }),
    }
  )
}

export async function apiPayPenalty(
  penaltyId: string
): Promise<PayPenaltyResponseDto> {
  return requestJson<PayPenaltyResponseDto>(
    `/api/penalties/${encodeURIComponent(penaltyId)}/pay`,
    {
      method: "POST",
    }
  )
}

export async function apiAddFavoriteStop(stopId: string): Promise<string[]> {
  return requestJson<string[]>(
    `/api/favorites/${encodeURIComponent(stopId)}`,
    {
      method: "POST",
    }
  )
}

export async function apiRemoveFavoriteStop(stopId: string): Promise<string[]> {
  return requestJson<string[]>(
    `/api/favorites/${encodeURIComponent(stopId)}`,
    {
      method: "DELETE",
    }
  )
}

export async function apiRecordSearch(
  query: string
): Promise<SearchEntryDto[]> {
  return requestJson<SearchEntryDto[]>("/api/search-history", {
    method: "POST",
    body: JSON.stringify({ query }),
  })
}
