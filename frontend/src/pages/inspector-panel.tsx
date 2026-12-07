import { useEffect, useState, type FormEvent } from "react"
import { cn } from "cn"

import {
  apiCancelPenalty,
  apiFetchInspections,
  apiFetchInspectorPenalties,
  apiIssuePenalty,
  apiVerifyTicket,
  type InspectionDto,
  type InspectorPenaltyDto,
} from "@/api/inspector"
import { useTheme } from "@/components/theme-provider"
import { Button } from "@/components/ui/button"
import { Input, NativeSelect } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { formatDateTime, formatMoney } from "@/lib/format"
import { penaltyStatusLabel, useAccount } from "@/state/account"
import { useRoutes } from "@/state/routes"

type InspectorTab = "kontrola" | "historia" | "mandaty"

const tabs: { id: InspectorTab; label: string }[] = [
  { id: "kontrola", label: "Kontrola" },
  { id: "historia", label: "Historia kontroli" },
  { id: "mandaty", label: "Wystawione mandaty" },
]

const penaltyPresets = [
  { label: "200,00 zł", value: "200.00" },
  { label: "300,00 zł", value: "300.00" },
]

export function InspectorPanel({ onLogout }: { onLogout: () => void }) {
  const { email } = useAccount()
  const { theme, setTheme } = useTheme()
  const { routes, loading: routesLoading } = useRoutes()

  const [tab, setTab] = useState<InspectorTab>("kontrola")
  const [notice, setNotice] = useState("")
  const [error, setError] = useState("")

  const [inspections, setInspections] = useState<InspectionDto[]>([])
  const [penalties, setPenalties] = useState<InspectorPenaltyDto[]>([])
  const [loadingData, setLoadingData] = useState(true)

  const [verifyRouteId, setVerifyRouteId] = useState("")
  const [ticketCode, setTicketCode] = useState("")
  const [verifying, setVerifying] = useState(false)
  const [lastCheck, setLastCheck] = useState<InspectionDto | null>(null)

  const [linkedInspectionId, setLinkedInspectionId] = useState<string | null>(
    null
  )
  const [penaltyRouteId, setPenaltyRouteId] = useState("")
  const [passengerEmail, setPassengerEmail] = useState("")
  const [offenderFullName, setOffenderFullName] = useState("")
  const [offenderDocumentId, setOffenderDocumentId] = useState("")
  const [amountPln, setAmountPln] = useState("200.00")
  const [dueDays, setDueDays] = useState("14")
  const [issuing, setIssuing] = useState(false)

  useEffect(() => {
    const controller = new AbortController()
    Promise.all([
      apiFetchInspections(controller.signal),
      apiFetchInspectorPenalties(controller.signal),
    ])
      .then(([loadedInspections, loadedPenalties]) => {
        setInspections(loadedInspections)
        setPenalties(loadedPenalties)
        setLoadingData(false)
      })
      .catch((err: unknown) => {
        if (controller.signal.aborted) return
        setError(
          err instanceof Error
            ? err.message
            : "Nie udało się pobrać danych kontrolera."
        )
        setLoadingData(false)
      })
    return () => controller.abort()
  }, [])

  async function onVerify(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setError("")
    setNotice("")
    if (!verifyRouteId) {
      setError("Wybierz linię kontroli.")
      return
    }
    if (!ticketCode.trim()) {
      setError("Wpisz kod biletu (np. TR-4F29C1).")
      return
    }
    setVerifying(true)
    try {
      const result = await apiVerifyTicket(ticketCode.trim(), verifyRouteId)
      setLastCheck(result)
      setInspections((prev) => [result, ...prev])
      setNotice(
        result.valid
          ? `Bilet ${result.ticketCode ?? ""} jest ważny.`
          : result.reason
      )
    } catch (err: unknown) {
      setError(
        err instanceof Error ? err.message : "Nie udało się sprawdzić biletu."
      )
    } finally {
      setVerifying(false)
    }
  }

  function preparePenaltyFromInspection(inspection: InspectionDto) {
    setLinkedInspectionId(inspection.id)
    setPenaltyRouteId(inspection.routeId ?? verifyRouteId)
    setPassengerEmail(inspection.passengerEmail ?? "")
    setOffenderFullName("")
    setOffenderDocumentId("")
    setError("")
    setTab("kontrola")
  }

  function clearLinkedInspection() {
    setLinkedInspectionId(null)
  }

  async function onIssuePenalty(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setError("")
    setNotice("")

    const parsedAmount = Number(amountPln.replace(",", "."))
    if (!Number.isFinite(parsedAmount) || parsedAmount < 1) {
      setError("Podaj poprawną kwotę mandatu (co najmniej 1,00 zł).")
      return
    }
    const parsedDueDays = Number.parseInt(dueDays, 10)
    if (!Number.isFinite(parsedDueDays) || parsedDueDays < 1) {
      setError("Podaj poprawny termin płatności w dniach.")
      return
    }
    if (!linkedInspectionId && !penaltyRouteId) {
      setError("Wybierz linię, na której wystawiasz mandat.")
      return
    }
    if (!passengerEmail.trim() && !offenderFullName.trim()) {
      setError("Podaj e-mail konta pasażera lub imię i nazwisko osoby.")
      return
    }

    setIssuing(true)
    try {
      const created = await apiIssuePenalty({
        inspectionId: linkedInspectionId ? Number(linkedInspectionId) : null,
        routeId: linkedInspectionId ? null : penaltyRouteId,
        passengerEmail: passengerEmail.trim() || null,
        offenderFullName: offenderFullName.trim() || null,
        offenderDocumentId: offenderDocumentId.trim() || null,
        amountCents: Math.round(parsedAmount * 100),
        dueDays: parsedDueDays,
      })

      setPenalties((prev) => [created, ...prev])
      if (linkedInspectionId) {
        setInspections((prev) =>
          prev.map((item) =>
            item.id === linkedInspectionId
              ? { ...item, hasPenalty: true }
              : item
          )
        )
        setLastCheck((prev) =>
          prev && prev.id === linkedInspectionId
            ? { ...prev, hasPenalty: true }
            : prev
        )
      } else {
        const refreshed = await apiFetchInspections()
        setInspections(refreshed)
      }

      setLinkedInspectionId(null)
      setPassengerEmail("")
      setOffenderFullName("")
      setOffenderDocumentId("")
      setNotice(
        `Wystawiono mandat ${created.penaltyNumber} na kwotę ${formatMoney(created.amountCents)}.`
      )
    } catch (err: unknown) {
      setError(
        err instanceof Error ? err.message : "Nie udało się wystawić mandatu."
      )
    } finally {
      setIssuing(false)
    }
  }

  async function onCancelPenalty(penaltyId: string) {
    setError("")
    setNotice("")
    try {
      const updated = await apiCancelPenalty(penaltyId)
      setPenalties((prev) =>
        prev.map((item) => (item.id === updated.id ? updated : item))
      )
      setNotice(`Anulowano mandat ${updated.penaltyNumber}.`)
    } catch (err: unknown) {
      setError(
        err instanceof Error ? err.message : "Nie udało się anulować mandatu."
      )
    }
  }

  const unpaidCount = penalties.filter((p) => p.status === "UNPAID").length

  return (
    <div className="min-h-svh bg-background text-foreground">
      <header className="sticky top-0 z-10 border-b bg-background">
        <div className="flex items-center justify-between gap-4 px-4 py-3 lg:px-6">
          <div className="min-w-0 leading-tight">
            <p className="text-sm font-medium">Transit · Kontroler</p>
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
          aria-label="Panel kontrolera"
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
                {item.id === "mandaty" && unpaidCount > 0
                  ? ` ${unpaidCount}`
                  : ""}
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
        {tab === "kontrola" ? (
          <div className="lg:grid lg:min-h-[calc(100svh-6.75rem)] lg:grid-cols-12">
            <section className="border-b px-4 py-5 lg:col-span-6 lg:border-r lg:border-b-0 lg:px-6">
              <h1 className="text-lg font-medium">Sprawdź bilet</h1>
              <p className="mt-1 text-sm text-muted-foreground">
                Weryfikacja po kodzie biletu zapisuje kontrolę w bazie danych.
              </p>

              <form
                className="mt-5 flex max-w-md flex-col gap-4"
                onSubmit={onVerify}
              >
                <div className="flex flex-col gap-2">
                  <Label htmlFor="verify-route">Linia kontroli</Label>
                  <NativeSelect
                    id="verify-route"
                    value={verifyRouteId}
                    onChange={(event) => {
                      setVerifyRouteId(event.target.value)
                      if (!linkedInspectionId && !penaltyRouteId) {
                        setPenaltyRouteId(event.target.value)
                      }
                    }}
                    disabled={routesLoading || verifying}
                  >
                    <option value="">
                      {routesLoading ? "Ładowanie linii…" : "Wybierz linię"}
                    </option>
                    {routes.map((route) => (
                      <option key={route.id} value={route.id}>
                        {route.shortName} · {route.longName}
                      </option>
                    ))}
                  </NativeSelect>
                </div>

                <div className="flex flex-col gap-2">
                  <Label htmlFor="ticket-code">Kod biletu</Label>
                  <Input
                    id="ticket-code"
                    placeholder="TR-4F29C1"
                    className="font-mono uppercase"
                    disabled={verifying}
                    value={ticketCode}
                    onChange={(event) => setTicketCode(event.target.value)}
                  />
                </div>

                <Button
                  type="submit"
                  className="h-10"
                  disabled={verifying || routesLoading}
                >
                  Sprawdź ważność
                </Button>
              </form>

              {lastCheck ? (
                <div className="mt-6 max-w-md border bg-card p-4">
                  <div className="flex items-baseline justify-between gap-2">
                    <p className="text-xs font-medium tracking-wide text-muted-foreground uppercase">
                      Wynik kontroli #{lastCheck.id}
                    </p>
                    <p
                      className={cn(
                        "text-xs font-medium uppercase",
                        lastCheck.valid ? "text-primary" : "text-destructive"
                      )}
                    >
                      {lastCheck.valid ? "Ważny" : "Nieważny"}
                    </p>
                  </div>
                  <p className="mt-2 text-base font-medium">
                    {lastCheck.reason}
                  </p>
                  <dl className="mt-3 space-y-1 text-sm text-muted-foreground">
                    <div>
                      Linia kontroli:{" "}
                      <span className="text-foreground">
                        {lastCheck.routeShortName}
                      </span>
                    </div>
                    {lastCheck.ticketRouteShortName ? (
                      <div>
                        Skasowany na linii:{" "}
                        <span className="text-foreground">
                          {lastCheck.ticketRouteShortName}
                        </span>
                      </div>
                    ) : null}
                    {lastCheck.ticketCode ? (
                      <div>
                        Kod:{" "}
                        <span className="font-mono text-foreground">
                          {lastCheck.ticketCode}
                        </span>
                        {lastCheck.ticketTypeName
                          ? ` (${lastCheck.ticketTypeName})`
                          : ""}
                      </div>
                    ) : null}
                    {lastCheck.passengerEmail ? (
                      <div>
                        Pasażer:{" "}
                        <span className="text-foreground">
                          {lastCheck.passengerEmail}
                        </span>
                      </div>
                    ) : null}
                    {lastCheck.expiresAt ? (
                      <div>
                        Ważny do:{" "}
                        <span className="text-foreground">
                          {formatDateTime(lastCheck.expiresAt)}
                        </span>
                      </div>
                    ) : null}
                  </dl>
                  {!lastCheck.valid && !lastCheck.hasPenalty ? (
                    <Button
                      type="button"
                      variant="outline"
                      className="mt-4 h-9"
                      onClick={() => preparePenaltyFromInspection(lastCheck)}
                    >
                      Wystaw mandat dla tej kontroli
                    </Button>
                  ) : null}
                </div>
              ) : null}
            </section>

            <section className="px-4 py-5 lg:col-span-6 lg:px-6">
              <div className="flex items-baseline justify-between gap-3">
                <div>
                  <h2 className="text-lg font-medium">Wystaw mandat</h2>
                  <p className="mt-1 text-sm text-muted-foreground">
                    {linkedInspectionId
                      ? `Powiązany z kontrolą #${linkedInspectionId}.`
                      : "Dla osoby bez biletu albo na podstawie kontroli."}
                  </p>
                </div>
                {linkedInspectionId ? (
                  <Button
                    type="button"
                    variant="ghost"
                    className="h-8 text-xs"
                    onClick={clearLinkedInspection}
                  >
                    Odłącz kontrolę
                  </Button>
                ) : null}
              </div>

              <form
                className="mt-5 flex max-w-md flex-col gap-4"
                onSubmit={onIssuePenalty}
              >
                {!linkedInspectionId ? (
                  <div className="flex flex-col gap-2">
                    <Label htmlFor="penalty-route">Linia</Label>
                    <NativeSelect
                      id="penalty-route"
                      value={penaltyRouteId}
                      onChange={(event) =>
                        setPenaltyRouteId(event.target.value)
                      }
                      disabled={routesLoading || issuing}
                    >
                      <option value="">
                        {routesLoading ? "Ładowanie linii…" : "Wybierz linię"}
                      </option>
                      {routes.map((route) => (
                        <option key={route.id} value={route.id}>
                          {route.shortName} · {route.longName}
                        </option>
                      ))}
                    </NativeSelect>
                  </div>
                ) : null}

                <div className="flex flex-col gap-2">
                  <Label htmlFor="penalty-email">
                    E-mail konta pasażera (opcjonalnie)
                  </Label>
                  <Input
                    id="penalty-email"
                    type="email"
                    placeholder="jan.nowak@pwr.edu.pl"
                    disabled={issuing}
                    value={passengerEmail}
                    onChange={(event) => setPassengerEmail(event.target.value)}
                  />
                </div>

                <div className="flex flex-col gap-2">
                  <Label htmlFor="offender-name">
                    Imię i nazwisko (gdy brak konta)
                  </Label>
                  <Input
                    id="offender-name"
                    placeholder="Jan Nowak"
                    disabled={issuing}
                    value={offenderFullName}
                    onChange={(event) =>
                      setOffenderFullName(event.target.value)
                    }
                  />
                </div>

                <div className="flex flex-col gap-2">
                  <Label htmlFor="offender-doc">
                    Numer dokumentu (opcjonalnie)
                  </Label>
                  <Input
                    id="offender-doc"
                    placeholder="ABC123456"
                    disabled={issuing}
                    value={offenderDocumentId}
                    onChange={(event) =>
                      setOffenderDocumentId(event.target.value)
                    }
                  />
                </div>

                <div className="grid grid-cols-2 gap-3">
                  <div className="flex flex-col gap-2">
                    <Label htmlFor="penalty-amount">Kwota (zł)</Label>
                    <Input
                      id="penalty-amount"
                      type="number"
                      step="0.01"
                      min="1"
                      required
                      disabled={issuing}
                      value={amountPln}
                      onChange={(event) => setAmountPln(event.target.value)}
                    />
                  </div>
                  <div className="flex flex-col gap-2">
                    <Label htmlFor="penalty-due">Termin (dni)</Label>
                    <Input
                      id="penalty-due"
                      type="number"
                      min="1"
                      max="90"
                      required
                      disabled={issuing}
                      value={dueDays}
                      onChange={(event) => setDueDays(event.target.value)}
                    />
                  </div>
                </div>

                <div className="flex flex-wrap gap-2">
                  {penaltyPresets.map((preset) => (
                    <Button
                      key={preset.value}
                      type="button"
                      variant="outline"
                      className="h-8 text-xs tabular-nums"
                      onClick={() => setAmountPln(preset.value)}
                    >
                      {preset.label}
                    </Button>
                  ))}
                </div>

                <Button type="submit" className="h-10" disabled={issuing}>
                  Wystaw mandat
                </Button>
              </form>
            </section>
          </div>
        ) : null}

        {tab === "historia" ? (
          <div>
            <div className="px-4 py-4 lg:px-6">
              <h1 className="text-lg font-medium">Historia kontroli</h1>
              <p className="mt-1 text-sm text-muted-foreground">
                {loadingData
                  ? "Ładowanie…"
                  : `Zapisano ${inspections.length} kontroli.`}
              </p>
            </div>
            <div className="overflow-x-auto">
              <table className="w-full min-w-[48rem] text-sm">
                <caption className="sr-only">Historia kontroli</caption>
                <thead className="text-left text-xs text-muted-foreground">
                  <tr className="border-y">
                    <th className="px-4 py-2 font-medium lg:px-6">Czas</th>
                    <th className="px-2 py-2 font-medium">Linia</th>
                    <th className="px-2 py-2 font-medium">Bilet</th>
                    <th className="px-2 py-2 font-medium">Pasażer</th>
                    <th className="px-2 py-2 font-medium">Wynik</th>
                    <th className="px-4 py-2 text-right font-medium lg:px-6">
                      Mandat
                    </th>
                  </tr>
                </thead>
                <tbody>
                  {inspections.map((item) => (
                    <tr key={item.id} className="border-b hover:bg-muted">
                      <td className="px-4 py-2.5 whitespace-nowrap text-muted-foreground lg:px-6">
                        {formatDateTime(item.inspectedAt)}
                      </td>
                      <td className="px-2 py-2.5 font-medium">
                        {item.routeShortName ?? "—"}
                      </td>
                      <td className="px-2 py-2.5 font-mono">
                        {item.ticketCode ?? "Brak"}
                      </td>
                      <td className="px-2 py-2.5">
                        {item.passengerEmail ?? "—"}
                      </td>
                      <td className="px-2 py-2.5">
                        <span
                          className={
                            item.valid ? "text-primary" : "text-destructive"
                          }
                        >
                          {item.valid ? "Ważny" : "Nieważny"}
                        </span>
                      </td>
                      <td className="px-4 py-2.5 text-right lg:px-6">
                        {item.hasPenalty ? (
                          <span className="text-xs text-muted-foreground">
                            Wystawiony
                          </span>
                        ) : !item.valid ? (
                          <Button
                            variant="outline"
                            className="h-8"
                            onClick={() => preparePenaltyFromInspection(item)}
                          >
                            Wystaw mandat
                          </Button>
                        ) : (
                          "—"
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        ) : null}

        {tab === "mandaty" ? (
          <div>
            <div className="px-4 py-4 lg:px-6">
              <h1 className="text-lg font-medium">Wystawione mandaty</h1>
              <p className="mt-1 text-sm text-muted-foreground">
                Mandaty przypisane do konta od razu pojawiają się w panelu
                pasażera.
              </p>
            </div>
            <div className="overflow-x-auto">
              <table className="w-full min-w-[52rem] text-sm">
                <caption className="sr-only">Wystawione mandaty</caption>
                <thead className="text-left text-xs text-muted-foreground">
                  <tr className="border-y">
                    <th className="px-4 py-2 font-medium lg:px-6">Numer</th>
                    <th className="px-2 py-2 font-medium">Linia</th>
                    <th className="px-2 py-2 font-medium">Osoba / Konto</th>
                    <th className="px-2 py-2 font-medium">Wystawiono</th>
                    <th className="px-2 py-2 font-medium">Termin</th>
                    <th className="px-2 py-2 text-right font-medium">Kwota</th>
                    <th className="px-2 py-2 font-medium">Status</th>
                    <th className="px-4 py-2 lg:px-6" />
                  </tr>
                </thead>
                <tbody>
                  {penalties.map((penalty) => (
                    <tr key={penalty.id} className="border-b hover:bg-muted">
                      <td className="px-4 py-2.5 font-medium lg:px-6">
                        {penalty.penaltyNumber}
                      </td>
                      <td className="px-2 py-2.5">
                        {penalty.routeShortName ?? "—"}
                      </td>
                      <td className="px-2 py-2.5">
                        <p>
                          {penalty.passengerEmail ??
                            penalty.offenderFullName ??
                            "—"}
                        </p>
                        {penalty.offenderFullName && penalty.passengerEmail ? (
                          <p className="text-xs text-muted-foreground">
                            {penalty.offenderFullName}
                          </p>
                        ) : null}
                        {penalty.offenderDocumentId ? (
                          <p className="text-xs text-muted-foreground">
                            Dok.: {penalty.offenderDocumentId}
                          </p>
                        ) : null}
                      </td>
                      <td className="px-2 py-2.5 whitespace-nowrap text-muted-foreground">
                        {formatDateTime(penalty.issuedAt)}
                      </td>
                      <td className="px-2 py-2.5 whitespace-nowrap">
                        {formatDateTime(penalty.dueDate)}
                      </td>
                      <td className="px-2 py-2.5 text-right tabular-nums">
                        {formatMoney(penalty.amountCents)}
                      </td>
                      <td className="px-2 py-2.5">
                        {penaltyStatusLabel(penalty.status)}
                      </td>
                      <td className="px-4 py-2.5 text-right lg:px-6">
                        {penalty.status === "UNPAID" ? (
                          <Button
                            variant="outline"
                            className="h-8"
                            onClick={() => onCancelPenalty(penalty.id)}
                          >
                            Anuluj
                          </Button>
                        ) : null}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        ) : null}
      </main>
    </div>
  )
}
