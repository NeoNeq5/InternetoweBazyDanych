import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from "react"

import {
  ApiError,
  apiAddFavoriteStop,
  apiFetchAccount,
  apiLogin,
  apiLogout,
  apiPayPenalty,
  apiPurchaseTicket,
  apiRecordSearch,
  apiRegister,
  apiRemoveFavoriteStop,
  apiTopUp,
  apiValidateTicket,
  type AccountStateDto,
  type PenaltyDto,
  type PenaltyStatus,
  type PurchasedTicketDto,
  type SearchEntryDto,
  type TicketTypeDto,
  type TransactionType,
  type WalletTransactionDto,
} from "@/api/account"
import { formatMoney } from "@/lib/format"

export type TicketType = TicketTypeDto
export type PurchasedTicket = PurchasedTicketDto
export type WalletTransaction = WalletTransactionDto
export type Penalty = PenaltyDto
export type SearchEntry = SearchEntryDto
export type { PenaltyStatus, TransactionType }

export const demoEmail = "anna.kowalska@pwr.edu.pl"

type State = {
  authenticated: boolean
  authLoading: boolean
  email: string
  role: "PASSENGER"
  balanceCents: number
  ticketTypes: TicketType[]
  tickets: PurchasedTicket[]
  transactions: WalletTransaction[]
  penalties: Penalty[]
  favoriteStopIds: string[]
  searches: SearchEntry[]
  notice: string
}

function emptyState(authLoading: boolean): State {
  return {
    authenticated: false,
    authLoading,
    email: "",
    role: "PASSENGER",
    balanceCents: 0,
    ticketTypes: [],
    tickets: [],
    transactions: [],
    penalties: [],
    favoriteStopIds: [],
    searches: [],
    notice: "",
  }
}

function fromDto(dto: AccountStateDto, notice = ""): State {
  return {
    authenticated: true,
    authLoading: false,
    email: dto.email,
    role: dto.role,
    balanceCents: dto.balanceCents,
    ticketTypes: dto.ticketTypes,
    tickets: dto.tickets,
    transactions: dto.transactions,
    penalties: dto.penalties,
    favoriteStopIds: dto.favoriteStopIds,
    searches: dto.searches,
    notice,
  }
}

type AuthResult = { ok: true } | { ok: false; error: string }

type AccountApi = State & {
  ticketTypeById: (id: string) => TicketType | undefined
  signIn: (email: string, password: string) => Promise<AuthResult>
  register: (email: string, password: string) => Promise<AuthResult>
  logout: () => Promise<void>
  topUp: (amountCents: number) => Promise<void>
  buy: (ticketTypeId: string) => Promise<void>
  validate: (ticketId: string, routeId: string) => Promise<void>
  pay: (penaltyId: string) => Promise<void>
  toggleFavorite: (stopId: string) => Promise<void>
  search: (query: string) => Promise<void>
  clearNotice: () => void
}

const AccountContext = createContext<AccountApi | null>(null)

export function AccountProvider({ children }: { children: ReactNode }) {
  const [state, setState] = useState<State>(() => emptyState(true))

  const handleSessionError = useCallback((error: unknown) => {
    if (error instanceof ApiError && error.status === 401) {
      setState(emptyState(false))
      return true
    }
    return false
  }, [])

  useEffect(() => {
    const controller = new AbortController()
    apiFetchAccount(controller.signal)
      .then((dto) => {
        setState(fromDto(dto))
      })
      .catch(() => {
        if (controller.signal.aborted) {
          return
        }
        setState(emptyState(false))
      })
    return () => controller.abort()
  }, [])

  const signIn = useCallback(
    async (rawEmail: string, password: string): Promise<AuthResult> => {
      try {
        await apiLogin(rawEmail.trim(), password)
        const dto = await apiFetchAccount()
        setState(fromDto(dto))
        return { ok: true }
      } catch (error: unknown) {
        const message =
          error instanceof Error
            ? error.message
            : "Nie udało się zalogować."
        return { ok: false, error: message }
      }
    },
    []
  )

  const register = useCallback(
    async (rawEmail: string, password: string): Promise<AuthResult> => {
      try {
        const email = rawEmail.trim().toLowerCase()
        await apiRegister(email, password)
        const dto = await apiFetchAccount()
        setState(fromDto(dto, `Utworzono konto ${dto.email}.`))
        return { ok: true }
      } catch (error: unknown) {
        const message =
          error instanceof Error
            ? error.message
            : "Nie udało się utworzyć konta."
        return { ok: false, error: message }
      }
    },
    []
  )

  const logout = useCallback(async () => {
    try {
      await apiLogout()
    } finally {
      setState(emptyState(false))
    }
  }, [])

  const topUp = useCallback(
    async (amountCents: number) => {
      try {
        const result = await apiTopUp(amountCents)
        setState((prev) => ({
          ...prev,
          balanceCents: result.balanceCents,
          transactions: [result.transaction, ...prev.transactions],
          notice: `Portfel zwiększony o ${formatMoney(amountCents)}.`,
        }))
      } catch (error: unknown) {
        if (handleSessionError(error)) return
        const message =
          error instanceof Error
            ? error.message
            : "Nie udało się doładować portfela."
        setState((prev) => ({ ...prev, notice: message }))
      }
    },
    [handleSessionError]
  )

  const buy = useCallback(
    async (ticketTypeId: string) => {
      try {
        const result = await apiPurchaseTicket(ticketTypeId)
        setState((prev) => {
          const tariff = prev.ticketTypes.find(
            (item) => item.id === result.ticket.ticketTypeId
          )
          return {
            ...prev,
            balanceCents: result.balanceCents,
            tickets: [result.ticket, ...prev.tickets],
            transactions: [result.transaction, ...prev.transactions],
            notice: `Kupiono ${tariff?.name ?? "bilet"} za ${formatMoney(result.ticket.pricePaidCents)}. Kod ${result.ticket.code} czeka na skasowanie.`,
          }
        })
      } catch (error: unknown) {
        if (handleSessionError(error)) return
        const message =
          error instanceof Error
            ? error.message
            : "Nie udało się kupić biletu."
        setState((prev) => ({ ...prev, notice: message }))
      }
    },
    [handleSessionError]
  )

  const validate = useCallback(
    async (ticketId: string, routeId: string) => {
      if (!routeId.trim()) {
        setState((prev) => ({
          ...prev,
          notice: "Wybierz linię, na której kasujesz bilet.",
        }))
        return
      }
      try {
        const updated = await apiValidateTicket(ticketId, routeId)
        const lineLabel = updated.routeShortName ?? routeId
        const expiresLabel = updated.expiresAt
          ? new Date(updated.expiresAt).toLocaleTimeString("pl-PL", {
              hour: "2-digit",
              minute: "2-digit",
            })
          : ""
        setState((prev) => ({
          ...prev,
          tickets: prev.tickets.map((item) =>
            item.id === updated.id ? updated : item
          ),
          notice: `${updated.code} skasowany na linii ${lineLabel}. Ważny do ${expiresLabel}.`,
        }))
      } catch (error: unknown) {
        if (handleSessionError(error)) return
        const message =
          error instanceof Error
            ? error.message
            : "Nie udało się skasować biletu."
        setState((prev) => ({ ...prev, notice: message }))
      }
    },
    [handleSessionError]
  )

  const pay = useCallback(
    async (penaltyId: string) => {
      try {
        const result = await apiPayPenalty(penaltyId)
        setState((prev) => ({
          ...prev,
          balanceCents: result.balanceCents,
          penalties: prev.penalties.map((item) =>
            item.id === result.penalty.id ? result.penalty : item
          ),
          transactions: [result.transaction, ...prev.transactions],
          notice: `Opłacono mandat ${result.penalty.penaltyNumber}.`,
        }))
      } catch (error: unknown) {
        if (handleSessionError(error)) return
        const message =
          error instanceof Error
            ? error.message
            : "Nie udało się opłacić mandatu."
        setState((prev) => ({ ...prev, notice: message }))
      }
    },
    [handleSessionError]
  )

  const toggleFavorite = useCallback(
    async (stopId: string) => {
      const exists = state.favoriteStopIds.includes(stopId)
      try {
        const favoriteStopIds = exists
          ? await apiRemoveFavoriteStop(stopId)
          : await apiAddFavoriteStop(stopId)
        setState((prev) => ({
          ...prev,
          favoriteStopIds,
          notice: "",
        }))
      } catch (error: unknown) {
        if (handleSessionError(error)) return
        const message =
          error instanceof Error
            ? error.message
            : "Nie udało się zaktualizować ulubionych przystanków."
        setState((prev) => ({ ...prev, notice: message }))
      }
    },
    [state.favoriteStopIds, handleSessionError]
  )

  const search = useCallback(
    async (rawQuery: string) => {
      const query = rawQuery.trim()
      if (!query) {
        return
      }
      try {
        const searches = await apiRecordSearch(query)
        setState((prev) => ({ ...prev, searches, notice: "" }))
      } catch (error: unknown) {
        handleSessionError(error)
      }
    },
    [handleSessionError]
  )

  const clearNotice = useCallback(() => {
    setState((prev) => (prev.notice ? { ...prev, notice: "" } : prev))
  }, [])

  const ticketTypeById = useCallback(
    (id: string) => state.ticketTypes.find((item) => item.id === id),
    [state.ticketTypes]
  )

  const api = useMemo<AccountApi>(
    () => ({
      ...state,
      ticketTypeById,
      signIn,
      register,
      logout,
      topUp,
      buy,
      validate,
      pay,
      toggleFavorite,
      search,
      clearNotice,
    }),
    [
      state,
      ticketTypeById,
      signIn,
      register,
      logout,
      topUp,
      buy,
      validate,
      pay,
      toggleFavorite,
      search,
      clearNotice,
    ]
  )

  return (
    <AccountContext.Provider value={api}>{children}</AccountContext.Provider>
  )
}

export function useAccount() {
  const account = useContext(AccountContext)
  if (!account) {
    throw new Error("useAccount must be used within AccountProvider")
  }
  return account
}

export function transactionLabel(type: TransactionType) {
  switch (type) {
    case "TOP_UP":
      return "Doładowanie"
    case "TICKET_PURCHASE":
      return "Zakup biletu"
    case "REFUND":
      return "Zwrot"
    case "PENALTY_PAYMENT":
      return "Opłata mandatu"
  }
}

export function penaltyStatusLabel(status: PenaltyStatus) {
  switch (status) {
    case "UNPAID":
      return "Wystawiony"
    case "PAID":
      return "Opłacony"
    case "APPEALED":
      return "Odwołany"
    case "CANCELLED":
      return "Anulowany"
  }
}
