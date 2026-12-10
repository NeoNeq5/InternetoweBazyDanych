Enum "user_role" {
  "passenger"
  "inspector"
  "admin"
}

Enum "vehicle_type" {
  "bus"
  "tram"
}

Table "gtfs_imports" {
  "import_id" bigserial [pk, increment]
  "fetched_at" timestamptz [not null, default: `now()`]
  "checksum" text [not null]
}

Table "routes" {
  "route_id" text [pk]
  "short_name" text [not null]
  "route_type" integer [not null]
}

Table "trips" {
  "trip_id" text [pk]
  "route_id" text [not null]
}

Table "stops" {
  "stop_id" text [pk]
  "stop_name" text [not null]
  "stop_lat" doubleprecision [not null]
  "stop_lon" doubleprecision [not null]
}

Table "stop_times" {
  "trip_id" text [not null]
  "stop_sequence" integer [not null]
  "stop_id" text [not null]
  "arrival_time" interval
  "departure_time" interval

  Indexes {
    (trip_id, stop_sequence) [pk]
  }
}

Table "vehicle_positions" {
  "position_id" bigserial [pk, increment]
  "line" text [not null]
  "route_id" text
  "vehicle_type" vehicle_type [not null]
  "mpk_course_id" bigint [not null]
  "lat" doubleprecision [not null]
  "lon" doubleprecision [not null]
  "fetched_at" timestamptz [not null]
}

Table "users" {
  "user_id" bigserial [pk, increment]
  "email" text [unique, not null]
  "password_hash" text [not null]
  "role" user_role [not null, default: 'passenger']
  "wallet_balance" numeric(10,2) [not null, default: 0]
}

Table "ticket_types" {
  "ticket_type_id" bigserial [pk, increment]
  "name" text [not null]
  "price" numeric(10,2) [not null]
  "validity_minutes" integer [not null]
  "is_active" boolean [not null, default: true]
}

Table "purchased_tickets" {
  "ticket_id" bigserial [pk, increment]
  "user_id" bigint [not null]
  "ticket_type_id" bigint [not null]
  "code" text [unique, not null]
  "price_paid" numeric(10,2) [not null]
  "purchased_at" timestamptz [not null, default: `now()`]
  "validated_at" timestamptz
}

Table "wallet_transactions" {
  "transaction_id" bigserial [pk, increment]
  "user_id" bigint [not null]
  "ticket_id" bigint
  "amount" numeric(10,2) [not null]
  "created_at" timestamptz [not null, default: `now()`]
}

Table "inspections" {
  "inspection_id" bigserial [pk, increment]
  "inspector_id" bigint [not null]
  "ticket_id" bigint
  "inspected_at" timestamptz [not null, default: `now()`]
  "is_valid" boolean [not null]
}

Table "penalties" {
  "penalty_id" bigserial [pk, increment]
  "inspection_id" bigint [not null]
  "user_id" bigint
  "amount" numeric(10,2) [not null]
  "issued_at" timestamptz [not null, default: `now()`]
}

Table "favorite_stops" {
  "user_id" bigint [not null]
  "stop_id" text [not null]

  Indexes {
    (user_id, stop_id) [pk]
  }
}

Table "search_history" {
  "search_id" bigserial [pk, increment]
  "user_id" bigint [not null]
  "query" text [not null]
  "searched_at" timestamptz [not null, default: `now()`]
}

Ref:"routes"."route_id" <? "trips"."route_id"

Ref:"trips"."trip_id" <? "stop_times"."trip_id"

Ref:"stops"."stop_id" <? "stop_times"."stop_id"

Ref:"routes"."route_id" ?<? "vehicle_positions"."route_id" [delete: set null]

Ref:"users"."user_id" <? "purchased_tickets"."user_id"

Ref:"ticket_types"."ticket_type_id" <? "purchased_tickets"."ticket_type_id"

Ref:"users"."user_id" <? "wallet_transactions"."user_id"

Ref:"purchased_tickets"."ticket_id" ?<? "wallet_transactions"."ticket_id"

Ref:"users"."user_id" <? "inspections"."inspector_id"

Ref:"purchased_tickets"."ticket_id" ?<? "inspections"."ticket_id"

Ref:"inspections"."inspection_id" <? "penalties"."inspection_id"

Ref:"users"."user_id" ?<? "penalties"."user_id"

Ref:"users"."user_id" <? "favorite_stops"."user_id"

Ref:"stops"."stop_id" <? "favorite_stops"."stop_id"

Ref:"users"."user_id" <? "search_history"."user_id"
