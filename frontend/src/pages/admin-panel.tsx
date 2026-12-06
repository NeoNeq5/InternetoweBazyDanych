import { useEffect, useState, type FormEvent } from "react"
import { cn } from "cn"

import {
  apiCreateInspector,
  apiCreateTicketType,
  apiFetchAdminTicketTypes,
  apiFetchAdminUsers,
  apiUpdateTicketType,
  apiUpdateUserRole,
  type AdminUserDto,
} from "@/api/admin"
import type { TicketTypeDto, UserRole } from "@/api/account"
import { useTheme } from "@/components/theme-provider"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { formatMoney, formatValidity } from "@/lib/format"
import { useAccount } from "@/state/account"

type AdminTab = "uzytkownicy" | "taryfa"

const tabs: { id: AdminTab; label: string }[] = [
  { id: "uzytkownicy", label: "Kontrolerzy i użytkownicy" },
  { id: "taryfa", label: "Cennik biletów" },
]

function roleLabel(role: UserRole) {
  switch (role) {
    case "ADMIN":
      return "Administrator"
    case "INSPECTOR":
      return "Kontroler"
    case "PASSENGER":
      return "Pasażer"
  }
}

export function AdminPanel({ onLogout }: { onLogout: () => void }) {
  const { email } = useAccount()
  const { theme, setTheme } = useTheme()

  const [tab, setTab] = useState<AdminTab>("uzytkownicy")
  const [notice, setNotice] = useState("")
  const [error, setError] = useState("")

  const [users, setUsers] = useState<AdminUserDto[]>([])
  const [ticketTypes, setTicketTypes] = useState<TicketTypeDto[]>([])
  const [loading, setLoading] = useState(true)

  const [userFilter, setUserFilter] = useState("")
  const [newInspectorEmail, setNewInspectorEmail] = useState("")
  const [newInspectorPassword, setNewInspectorPassword] = useState("")
  const [creatingInspector, setCreatingInspector] = useState(false)

  const [editingTicketId, setEditingTicketId] = useState<string | null>(null)
  const [ticketName, setTicketName] = useState("")
  const [ticketPricePln, setTicketPricePln] = useState("")
  const [ticketMinutes, setTicketMinutes] = useState("")
  const [ticketActive, setTicketActive] = useState(true)
  const [savingTicket, setSavingTicket] = useState(false)

  useEffect(() => {
    const controller = new AbortController()
    Promise.all([
      apiFetchAdminUsers(controller.signal),
      apiFetchAdminTicketTypes(controller.signal),
    ])
      .then(([loadedUsers, loadedTariffs]) => {
        setUsers(loadedUsers)
        setTicketTypes(loadedTariffs)
        setLoading(false)
      })
      .catch((err: unknown) => {
        if (controller.signal.aborted) return
        setError(
          err instanceof Error
            ? err.message
            : "Nie udało się pobrać danych administratora."
        )
        setLoading(false)
      })
    return () => controller.abort()
  }, [])

  async function onCreateInspector(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setError("")
    setNotice("")
    if (!newInspectorEmail.trim() || newInspectorPassword.length < 8) {
      setError("Podaj poprawny e-mail i hasło (min. 8 znaków).")
      return
    }
    setCreatingInspector(true)
    try {
      const created = await apiCreateInspector(
        newInspectorEmail.trim(),
        newInspectorPassword
      )
      setUsers((prev) => [...prev, created])
      setNewInspectorEmail("")
      setNewInspectorPassword("")
      setNotice(`Utworzono konto kontrolera ${created.email}.`)
    } catch (err: unknown) {
      setError(
        err instanceof Error
          ? err.message
          : "Nie udało się utworzyć konta kontrolera."
      )
    } finally {
      setCreatingInspector(false)
    }
  }

  async function onToggleInspectorRole(user: AdminUserDto) {
    setError("")
    setNotice("")
    const nextRole = user.role === "INSPECTOR" ? "PASSENGER" : "INSPECTOR"
    try {
      const updated = await apiUpdateUserRole(user.id, nextRole)
      setUsers((prev) =>
        prev.map((item) => (item.id === updated.id ? updated : item))
      )
      setNotice(
        nextRole === "INSPECTOR"
          ? `Nadano uprawnienia kontrolera użytkownikowi ${updated.email}.`
          : `Odebrano uprawnienia kontrolera użytkownikowi ${updated.email}.`
      )
    } catch (err: unknown) {
      setError(
        err instanceof Error ? err.message : "Nie udało się zmienić roli."
      )
    }
  }

  function startEditTicket(tariff: TicketTypeDto) {
    setEditingTicketId(tariff.id)
    setTicketName(tariff.name)
    setTicketPricePln((tariff.priceCents / 100).toFixed(2))
    setTicketMinutes(String(tariff.validityMinutes))
    setTicketActive(tariff.active)
    setError("")
    setNotice("")
  }

  function resetTicketForm() {
    setEditingTicketId(null)
    setTicketName("")
    setTicketPricePln("")
    setTicketMinutes("")
    setTicketActive(true)
  }

  async function onSaveTicket(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setError("")
    setNotice("")

    const parsedPrice = Number(ticketPricePln.replace(",", "."))
    const parsedMinutes = Number.parseInt(ticketMinutes, 10)
    if (!ticketName.trim()) {
      setError("Podaj nazwę biletu.")
      return
    }
    if (!Number.isFinite(parsedPrice) || parsedPrice < 1) {
      setError("Podaj poprawną cenę (co najmniej 1,00 zł).")
      return
    }
    if (!Number.isFinite(parsedMinutes) || parsedMinutes < 1) {
      setError("Podaj poprawny czas ważności w minutach.")
      return
    }

    const payload = {
      name: ticketName.trim(),
      priceCents: Math.round(parsedPrice * 100),
      validityMinutes: parsedMinutes,
      active: ticketActive,
    }

    setSavingTicket(true)
    try {
      if (editingTicketId) {
        const updated = await apiUpdateTicketType(editingTicketId, payload)
        setTicketTypes((prev) =>
          prev
            .map((item) => (item.id === updated.id ? updated : item))
            .sort(
              (a, b) =>
                a.validityMinutes - b.validityMinutes ||
                a.priceCents - b.priceCents
            )
        )
        setNotice(`Zaktualizowano taryfę „${updated.name}”.`)
      } else {
        const created = await apiCreateTicketType(payload)
        setTicketTypes((prev) =>
          [...prev, created].sort(
            (a, b) =>
              a.validityMinutes - b.validityMinutes ||
              a.priceCents - b.priceCents
          )
        )
        setNotice(`Dodano taryfę „${created.name}”.`)
      }
      resetTicketForm()
    } catch (err: unknown) {
      setError(
        err instanceof Error ? err.message : "Nie udało się zapisać taryfy."
      )
    } finally {
      setSavingTicket(false)
    }
  }

  async function onToggleTicketActive(tariff: TicketTypeDto) {
    setError("")
    setNotice("")
    try {
      const updated = await apiUpdateTicketType(tariff.id, {
        name: tariff.name,
        priceCents: tariff.priceCents,
        validityMinutes: tariff.validityMinutes,
        active: !tariff.active,
      })
      setTicketTypes((prev) =>
        prev.map((item) => (item.id === updated.id ? updated : item))
      )
      setNotice(
        updated.active
          ? `Aktywowano bilet „${updated.name}”.`
          : `Wyłączono bilet „${updated.name}”.`
      )
    } catch (err: unknown) {
      setError(
        err instanceof Error
          ? err.message
          : "Nie udało się zmienić statusu biletu."
      )
    }
  }

  const normalizedFilter = userFilter.trim().toLowerCase()
  const filteredUsers = normalizedFilter
    ? users.filter((u) => u.email.toLowerCase().includes(normalizedFilter))
    : users
  const inspectorCount = users.filter((u) => u.role === "INSPECTOR").length

  return (
    <div className="min-h-svh bg-background text-foreground">
      <header className="sticky top-0 z-10 border-b bg-background">
        <div className="flex items-center justify-between gap-4 px-4 py-3 lg:px-6">
          <div className="min-w-0 leading-tight">
            <p className="text-sm font-medium">Transit · Administrator</p>
            <p className="truncate text-xs text-muted-foreground">{email}</p>
          </div>
          <div className="flex shrink-0 items-center gap-2">
            <Button
              variant="ghost"
              className="h-9"
              onClick={() => setTheme(theme === "dark" ? "light" : "dark")}
            >
              {theme === "dark" ? "Jasny" : "Ciemny"}
            </Button>
            <Button variant="ghost" className="h-9" onClick={onLogout}>
              Wyloguj
            </Button>
          </div>
        </div>
        <nav
          className="flex gap-1 overflow-x-auto border-t px-2"
          aria-label="Panel administratora"
        >
          {tabs.map((item) => {
            const active = item.id === tab
            return (
              <Button
                key={item.id}
                variant="ghost"
                className={cn(
                  "h-10 rounded-none px-3",
                  active && "bg-muted text-foreground"
                )}
                aria-current={active ? "page" : undefined}
                onClick={() => {
                  setTab(item.id)
                  setNotice("")
                  setError("")
                }}
              >
                {item.label}
              </Button>
            )
          })}
        </nav>
        {notice ? (
          <div className="flex items-start justify-between gap-4 border-t bg-accent px-4 py-2 text-sm text-accent-foreground lg:px-6">
            <p role="status">{notice}</p>
            <button
              type="button"
              className="shrink-0 underline-offset-2 hover:underline"
              onClick={() => setNotice("")}
            >
              Zamknij
            </button>
          </div>
        ) : null}
        {error ? (
          <div className="flex items-start justify-between gap-4 border-t bg-destructive/10 px-4 py-2 text-sm text-destructive lg:px-6">
            <p role="alert">{error}</p>
            <button
              type="button"
              className="shrink-0 underline-offset-2 hover:underline"
              onClick={() => setError("")}
            >
              Zamknij
            </button>
          </div>
        ) : null}
      </header>

      <main>
        {tab === "uzytkownicy" ? (
          <div className="lg:grid lg:min-h-[calc(100svh-6.75rem)] lg:grid-cols-12">
            <section className="border-b px-4 py-5 lg:col-span-4 lg:border-r lg:border-b-0 lg:px-6">
              <h1 className="text-lg font-medium">Nowy kontroler</h1>
              <p className="mt-1 text-sm text-muted-foreground">
                Utwórz dedykowane konto kontrolera albo nadaj uprawnienia
                istniejącemu użytkownikowi z listy obok.
              </p>

              <form
                className="mt-5 flex max-w-sm flex-col gap-4"
                onSubmit={onCreateInspector}
              >
                <div className="flex flex-col gap-2">
                  <Label htmlFor="inspector-email">E-mail kontrolera</Label>
                  <Input
                    id="inspector-email"
                    type="email"
                    placeholder="kontroler@transit.pwr.edu.pl"
                    required
                    disabled={creatingInspector}
                    value={newInspectorEmail}
                    onChange={(event) =>
                      setNewInspectorEmail(event.target.value)
                    }
                  />
                </div>
                <div className="flex flex-col gap-2">
                  <Label htmlFor="inspector-password">Hasło początkowe</Label>
                  <Input
                    id="inspector-password"
                    type="password"
                    required
                    disabled={creatingInspector}
                    value={newInspectorPassword}
                    onChange={(event) =>
                      setNewInspectorPassword(event.target.value)
                    }
                  />
                </div>
                <Button
                  type="submit"
                  className="h-10"
                  disabled={creatingInspector}
                >
                  Utwórz konto kontrolera
                </Button>
              </form>
            </section>

            <section className="lg:col-span-8">
              <div className="flex flex-wrap items-end justify-between gap-3 px-4 py-4 lg:px-6">
                <div>
                  <h2 className="text-lg font-medium">Użytkownicy</h2>
                  <p className="mt-1 text-sm text-muted-foreground">
                    {loading
                      ? "Ładowanie…"
                      : `Kont w systemie: ${users.length} (kontrolerów: ${inspectorCount}).`}
                  </p>
                </div>
                <div className="w-full max-w-xs">
                  <Input
                    placeholder="Szukaj po e-mailu…"
                    value={userFilter}
                    onChange={(event) => setUserFilter(event.target.value)}
                  />
                </div>
              </div>

              <div className="overflow-x-auto">
                <table className="w-full min-w-[36rem] text-sm">
                  <caption className="sr-only">Lista użytkowników</caption>
                  <thead className="text-left text-xs text-muted-foreground">
                    <tr className="border-y">
                      <th className="px-4 py-2 font-medium lg:px-6">E-mail</th>
                      <th className="px-2 py-2 font-medium">Rola</th>
                      <th className="px-2 py-2 text-right font-medium">
                        Portfel
                      </th>
                      <th className="px-4 py-2 text-right font-medium lg:px-6">
                        Uprawnienia
                      </th>
                    </tr>
                  </thead>
                  <tbody>
                    {filteredUsers.map((user) => (
                      <tr key={user.id} className="border-b hover:bg-muted">
                        <td className="px-4 py-2.5 font-medium lg:px-6">
                          {user.email}
                        </td>
                        <td className="px-2 py-2.5">{roleLabel(user.role)}</td>
                        <td className="px-2 py-2.5 text-right tabular-nums text-muted-foreground">
                          {formatMoney(user.balanceCents)}
                        </td>
                        <td className="px-4 py-2.5 text-right lg:px-6">
                          {user.role === "ADMIN" ? (
                            <span className="text-xs text-muted-foreground">
                              Zarządca
                            </span>
                          ) : (
                            <Button
                              variant={
                                user.role === "INSPECTOR"
                                  ? "outline"
                                  : "default"
                              }
                              className="h-8"
                              onClick={() => onToggleInspectorRole(user)}
                            >
                              {user.role === "INSPECTOR"
                                ? "Odbierz rolę kontrolera"
                                : "Nadaj rolę kontrolera"}
                            </Button>
                          )}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </section>
          </div>
        ) : null}

        {tab === "taryfa" ? (
          <div className="lg:grid lg:min-h-[calc(100svh-6.75rem)] lg:grid-cols-12">
            <section className="border-b px-4 py-5 lg:col-span-4 lg:border-r lg:border-b-0 lg:px-6">
              <div className="flex items-baseline justify-between gap-2">
                <h1 className="text-lg font-medium">
                  {editingTicketId ? "Edytuj bilet" : "Nowy rodzaj biletu"}
                </h1>
                {editingTicketId ? (
                  <Button
                    type="button"
                    variant="ghost"
                    className="h-8 text-xs"
                    onClick={resetTicketForm}
                  >
                    Anuluj edycję
                  </Button>
                ) : null}
              </div>
              <p className="mt-1 text-sm text-muted-foreground">
                Zmiana ceny dotyczy tylko przyszłych zakupów; wcześniej kupione
                bilety zachowują zapisaną cenę.
              </p>

              <form
                className="mt-5 flex max-w-sm flex-col gap-4"
                onSubmit={onSaveTicket}
              >
                <div className="flex flex-col gap-2">
                  <Label htmlFor="ticket-name">Nazwa</Label>
                  <Input
                    id="ticket-name"
                    placeholder="np. 45 minut"
                    required
                    disabled={savingTicket}
                    value={ticketName}
                    onChange={(event) => setTicketName(event.target.value)}
                  />
                </div>
                <div className="grid grid-cols-2 gap-3">
                  <div className="flex flex-col gap-2">
                    <Label htmlFor="ticket-minutes">Ważność (min)</Label>
                    <Input
                      id="ticket-minutes"
                      type="number"
                      min="1"
                      max="43200"
                      required
                      disabled={savingTicket}
                      value={ticketMinutes}
                      onChange={(event) => setTicketMinutes(event.target.value)}
                    />
                  </div>
                  <div className="flex flex-col gap-2">
                    <Label htmlFor="ticket-price">Cena (zł)</Label>
                    <Input
                      id="ticket-price"
                      type="number"
                      step="0.01"
                      min="1"
                      required
                      disabled={savingTicket}
                      value={ticketPricePln}
                      onChange={(event) =>
                        setTicketPricePln(event.target.value)
                      }
                    />
                  </div>
                </div>
                <label className="flex items-center gap-2 text-sm">
                  <input
                    type="checkbox"
                    checked={ticketActive}
                    disabled={savingTicket}
                    onChange={(event) => setTicketActive(event.target.checked)}
                  />
                  Dostępny w sprzedaży
                </label>
                <Button type="submit" className="h-10" disabled={savingTicket}>
                  {editingTicketId ? "Zapisz zmiany" : "Dodaj do cennika"}
                </Button>
              </form>
            </section>

            <section className="lg:col-span-8">
              <div className="px-4 py-4 lg:px-6">
                <h2 className="text-lg font-medium">Cennik biletów</h2>
                <p className="mt-1 text-sm text-muted-foreground">
                  Aktywne taryfy są widoczne w panelu pasażera.
                </p>
              </div>
              <div className="overflow-x-auto">
                <table className="w-full min-w-[36rem] text-sm">
                  <caption className="sr-only">Cennik biletów</caption>
                  <thead className="text-left text-xs text-muted-foreground">
                    <tr className="border-y">
                      <th className="px-4 py-2 font-medium lg:px-6">Nazwa</th>
                      <th className="px-2 py-2 font-medium">Ważność</th>
                      <th className="px-2 py-2 text-right font-medium">Cena</th>
                      <th className="px-2 py-2 font-medium">Status</th>
                      <th className="px-4 py-2 text-right font-medium lg:px-6">
                        Akcje
                      </th>
                    </tr>
                  </thead>
                  <tbody>
                    {ticketTypes.map((tariff) => (
                      <tr key={tariff.id} className="border-b hover:bg-muted">
                        <td className="px-4 py-2.5 font-medium lg:px-6">
                          {tariff.name}
                        </td>
                        <td className="px-2 py-2.5 text-muted-foreground">
                          {formatValidity(tariff.validityMinutes)}
                        </td>
                        <td className="px-2 py-2.5 text-right tabular-nums">
                          {formatMoney(tariff.priceCents)}
                        </td>
                        <td className="px-2 py-2.5">
                          {tariff.active ? "Aktywny" : "Wyłączony"}
                        </td>
                        <td className="px-4 py-2.5 text-right lg:px-6">
                          <div className="flex justify-end gap-2">
                            <Button
                              variant="outline"
                              className="h-8"
                              onClick={() => startEditTicket(tariff)}
                            >
                              Edytuj
                            </Button>
                            <Button
                              variant="ghost"
                              className="h-8"
                              onClick={() => onToggleTicketActive(tariff)}
                            >
                              {tariff.active ? "Wyłącz" : "Aktywuj"}
                            </Button>
                          </div>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </section>
          </div>
        ) : null}
      </main>
    </div>
  )
}
