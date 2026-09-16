import { http, HttpResponse } from "msw";
import type { ApiError, Reservation, StockLevel } from "../api/types";

export const SKU = "SKU-TEST";
const DEMO_SKU = "DEMO-1";

export function stock(overrides: Partial<StockLevel> = {}): StockLevel {
  return { sku: SKU, location: "MAIN", onHand: 5, reserved: 0, available: 5, version: 0, ...overrides };
}

export function reservation(overrides: Partial<Reservation> = {}): Reservation {
  return {
    id: "srv-1",
    sku: SKU,
    quantity: 1,
    status: "PENDING",
    idempotencyKey: "k",
    orderRef: null,
    createdAt: new Date().toISOString(),
    expiresAt: new Date().toISOString(),
    settledAt: null,
    ...overrides,
  };
}

function nowIso() {
  return new Date().toISOString();
}

function plusMinutesIso(minutes: number) {
  return new Date(Date.now() + minutes * 60_000).toISOString();
}

function apiError(status: number, code: ApiError["code"], message: string, details: Record<string, unknown>) {
  return HttpResponse.json<ApiError>(
    { code, message, timestamp: nowIso(), details },
    { status },
  );
}

function createHandlers(options: { stateful: boolean; seedSku: string }) {
  let stockState = stock({
    sku: options.seedSku,
    onHand: options.stateful ? 12 : 5,
    reserved: options.stateful ? 2 : 0,
    available: options.stateful ? 10 : 5,
    version: 1,
  });

  let reservationState: Reservation[] = options.stateful
    ? [
        reservation({
          id: "res-demo-1",
          sku: options.seedSku,
          quantity: 2,
          status: "PENDING",
          idempotencyKey: "demo-seed",
          createdAt: nowIso(),
          expiresAt: plusMinutesIso(15),
        }),
      ]
    : [];

  return [
    http.get("/api/v1/stock/:sku", ({ params }) => {
      const requestedSku = String(params.sku);
      if (!options.stateful) {
        return HttpResponse.json(stock({ sku: requestedSku }));
      }
      if (requestedSku !== stockState.sku) {
        return apiError(404, "UNKNOWN_SKU", `SKU ${requestedSku} does not exist`, { sku: requestedSku });
      }
      return HttpResponse.json(stockState);
    }),

    http.get("/api/v1/reservations", () => HttpResponse.json(reservationState)),

    http.post("/api/v1/stock", async ({ request }) => {
      const body = (await request.json()) as { sku: string; onHand: number };
      const skuValue = body.sku?.trim();
      const onHand = Number(body.onHand);

      if (!skuValue || !Number.isFinite(onHand) || onHand < 0) {
        return apiError(422, "VALIDATION_FAILED", "sku and onHand are required", { sku: body.sku, onHand: body.onHand });
      }

      const nextStock = stock({
        sku: skuValue,
        onHand,
        reserved: 0,
        available: onHand,
        version: stockState.version + 1,
      });

      if (options.stateful) {
        stockState = nextStock;
        reservationState = [];
      }

      return HttpResponse.json(nextStock, { status: 201 });
    }),

    http.post("/api/v1/reservations", async ({ request }) => {
      const body = (await request.json()) as { sku: string; quantity: number; idempotencyKey: string };
      const quantity = Number(body.quantity);

      if (!body.sku || !body.idempotencyKey || !Number.isFinite(quantity) || quantity <= 0) {
        return apiError(422, "VALIDATION_FAILED", "sku, quantity, and idempotencyKey are required", {
          sku: body.sku,
          quantity: body.quantity,
          idempotencyKey: body.idempotencyKey,
        });
      }

      if (!options.stateful) {
        return HttpResponse.json(
          reservation({ id: "srv-created", quantity, idempotencyKey: body.idempotencyKey, sku: body.sku }),
          { status: 201 },
        );
      }

      if (body.sku !== stockState.sku) {
        return apiError(404, "UNKNOWN_SKU", `SKU ${body.sku} does not exist`, { sku: body.sku });
      }

      if (quantity > stockState.available) {
        return apiError(409, "INSUFFICIENT_STOCK", "Requested quantity exceeds available stock", {
          sku: body.sku,
          available: stockState.available,
          requested: quantity,
        });
      }

      const created = reservation({
        id: `res-${crypto.randomUUID().slice(0, 8)}`,
        sku: body.sku,
        quantity,
        status: "PENDING",
        idempotencyKey: body.idempotencyKey,
        createdAt: nowIso(),
        expiresAt: plusMinutesIso(15),
        settledAt: null,
      });

      stockState = {
        ...stockState,
        reserved: stockState.reserved + quantity,
        available: stockState.available - quantity,
        version: stockState.version + 1,
      };
      reservationState = [created, ...reservationState].slice(0, 50);

      return HttpResponse.json(created, { status: 201 });
    }),

    http.delete("/api/v1/reservations/:id", ({ params }) => {
      const id = String(params.id);

      if (!options.stateful) {
        return HttpResponse.json(
          reservation({ id, status: "RELEASED", settledAt: nowIso() }),
        );
      }

      const idx = reservationState.findIndex((entry) => entry.id === id);
      if (idx < 0) {
        return apiError(404, "RESERVATION_NOT_FOUND", `Reservation ${id} was not found`, { id });
      }

      const current = reservationState[idx];
      if (current.status !== "PENDING") {
        return HttpResponse.json(current);
      }

      const released: Reservation = {
        ...current,
        status: "RELEASED",
        settledAt: nowIso(),
      };
      reservationState[idx] = released;

      stockState = {
        ...stockState,
        reserved: Math.max(0, stockState.reserved - current.quantity),
        available: stockState.available + current.quantity,
        version: stockState.version + 1,
      };

      return HttpResponse.json(released);
    }),
  ];
}

/** Default happy-path handlers; individual tests override with server.use(). */
export const handlers = createHandlers({ stateful: false, seedSku: SKU });

/** Browser-only demo handlers so the UI is fully explorable without backend services. */
export const demoHandlers = createHandlers({ stateful: true, seedSku: DEMO_SKU });
