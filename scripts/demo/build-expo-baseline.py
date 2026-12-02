"""Builds src/main/resources/demo/baseline-expo.json from baseline-seed.json.

The expo runs on 03/12/2026 with the real time of day (CREDI_CLOCK_FIXED_DATE=2026-12-03).
The seed story is anchored to 10/11/2026, so this script:

1. Moves every date and timestamp 23 days forward (BCRP cap periods in parametro_tasa stay put).
2. Moves the billing cycle of the four seed clients from cut-off day 25 / payment day 5 to
   cut-off day 17 / payment day 28. Day 28 exists in every month, so every interval of the story
   (5 days late, 25 days of grace, 31/31/28 days between instalments...) stays identical and all
   amounts match the seed figures.
3. Adds CLI-005 (Luis), whose cycle closed on 02/12 at 23:59 with two single-payment purchases and
   no generated cut-off yet, for the live "Generar listas del corte" case.

Usage (from the backend folder): python scripts/demo/build-expo-baseline.py
"""

import json
import re
import sys
from datetime import date, datetime, timedelta
from decimal import Decimal
from pathlib import Path

SHIFT = timedelta(days=23)
SEED_CUTOFF_DAY, SEED_PAYMENT_DAY = 25, 5
EXPO_CUTOFF_DAY, EXPO_PAYMENT_DAY = 17, 28
UNSHIFTED_TABLES = {"parametro_tasa"}
DATE_RE = re.compile(r"^\d{4}-\d{2}-\d{2}$")
TIMESTAMP_RE = re.compile(r"^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}$")
DATE_LIKE_RE = re.compile(r"^\d{4}-\d{2}-\d{2}")
TABLE_ORDER_HINT = "tables"

ROOT = Path(__file__).resolve().parents[2]
SEED = ROOT / "src/main/resources/demo/baseline-seed.json"
EXPO = ROOT / "src/main/resources/demo/baseline-expo.json"

STORE_ID = "11111111-1111-4111-8111-000000000001"
STORE_USER_ID = "22222222-2222-4222-8222-000000000002"
LUIS_ID = "33333333-3333-4333-8333-000000000005"
LUIS_CONDITION_ID = "44444444-4444-4444-8444-000000000005"
LUIS_PURCHASES = [
    {
        "id": "66666666-6666-4666-8666-000000000007",
        "ticket": "REC-9052",
        "at": "2026-11-20T18:10:00",
        "summary": "Leche evaporada y azucar",
        "lines": [("LAC-003", 12), ("ABA-022", 5)],
        "audit_id": "eeeeeeee-eeee-4eee-8eee-000000000052",
    },
    {
        "id": "66666666-6666-4666-8666-000000000008",
        "ticket": "REC-9098",
        "at": "2026-12-01T19:05:00",
        "summary": "Agua mineral y fideos",
        "lines": [("BEB-002", 6), ("ABA-002", 10)],
        "audit_id": "eeeeeeee-eeee-4eee-8eee-000000000098",
    },
]


def fail(message):
    sys.exit("ERROR: " + message)


def shift_value(value):
    if isinstance(value, dict):
        return {key: shift_value(item) for key, item in value.items()}
    if isinstance(value, list):
        return [shift_value(item) for item in value]
    if not isinstance(value, str) or not DATE_LIKE_RE.match(value):
        return value
    if DATE_RE.match(value):
        return (date.fromisoformat(value) + SHIFT).isoformat()
    if TIMESTAMP_RE.match(value):
        return (datetime.fromisoformat(value) + SHIFT).strftime("%Y-%m-%dT%H:%M:%S")
    fail("unexpected date format: " + value)


def money(value):
    return float(Decimal(str(value)).quantize(Decimal("0.01")))


def check_float_round_trip(node):
    """Fails if any number in the seed would lose precision as a Python float."""
    if isinstance(node, dict):
        for value in node.values():
            check_float_round_trip(value)
    elif isinstance(node, list):
        for value in node:
            check_float_round_trip(value)
    elif isinstance(node, Decimal):
        if Decimal(repr(float(node))) != node:
            fail("number loses precision as float: " + str(node))


def to_float(node):
    if isinstance(node, dict):
        return {key: to_float(value) for key, value in node.items()}
    if isinstance(node, list):
        return [to_float(value) for value in node]
    if isinstance(node, Decimal):
        return float(node)
    return node


def add_luis(tables):
    products = {row["codigo"]: row for row in tables["producto_servicio"] if row["id_tienda"] == STORE_ID}
    template_client = next(row for row in tables["cliente"] if row["codigo_cliente"] == "CLI-001")
    template_condition = next(row for row in tables["condicion_crediticia"]
                              if row["id_cliente"] == template_client["id_cliente"])
    template_purchase = next(row for row in tables["compra"] if row["codigo_ticket"] == "REC-8840")
    template_audit = next(row for row in tables["auditoria"] if row["accion"] == "REGISTRAR_COMPRA")

    tables["cliente"].append({
        **template_client,
        "nombres": "Luis Alberto",
        "apellidos": "Paredes Rios",
        "telefono": "+51 987 654 325",
        "direccion": "Jr. Las Magnolias 145, Los Olivos",
        "created_at": "2026-11-02T09:00:00",
        "id_cliente": LUIS_ID,
        "id_usuario": None,
        "codigo_cliente": "CLI-005",
        "numero_documento": "45127836",
    })
    tables["condicion_crediticia"].append({
        **template_condition,
        "id_condicion": LUIS_CONDITION_ID,
        "id_cliente": LUIS_ID,
        "limite_credito": 600.0,
        "dia_corte": 2,
        "hora_corte": "23:59:00",
        "dia_pago": 12,
        "vigente_desde": "2026-11-02T09:00:00",
        "vigente_hasta": None,
    })

    next_detail = 1 + max(int(row["id_detalle"][-12:]) for row in tables["detalle_compra"])
    for purchase in LUIS_PURCHASES:
        total = Decimal("0")
        for line_number, (code, quantity) in enumerate(purchase["lines"], start=1):
            product = products.get(code) or fail("product not found: " + code)
            unit = Decimal(str(product["precio_credito"]))
            subtotal = unit * quantity
            total += subtotal
            tables["detalle_compra"].append({
                "cantidad": float(quantity),
                "subtotal": money(subtotal),
                "id_compra": purchase["id"],
                "id_detalle": "77777777-7777-4777-8777-%012d" % next_detail,
                "id_producto": product["id_producto"],
                "numero_linea": line_number,
                "precio_unitario_credito": money(unit),
            })
            next_detail += 1
        tables["compra"].append({
            **template_purchase,
            "id_compra": purchase["id"],
            "fecha_hora": purchase["at"],
            "id_cliente": LUIS_ID,
            "id_condicion": LUIS_CONDITION_ID,
            "codigo_ticket": purchase["ticket"],
            "numero_cuotas": 1,
            "total_credito": money(total),
            "descripcion_resumen": purchase["summary"],
            "id_usuario_registro": STORE_USER_ID,
        })
        tables["auditoria"].append({
            **template_audit,
            "fecha_hora": purchase["at"],
            "id_registro": purchase["id"],
            "detalle_json": {"total": money(total), "cuotas": 1, "ticket": purchase["ticket"],
                             "modalidad": "PAGO_UNICO"},
            "id_auditoria": purchase["audit_id"],
        })
        print("  %s %s total %.2f" % (purchase["ticket"], purchase["at"], money(total)))


def write_json(data, path):
    lines = ["{", '"version":%s,' % json.dumps(data["version"]), '"tables":{']
    names = sorted(data["tables"])
    for index, name in enumerate(names):
        rows = data["tables"][name]
        lines.append('"%s":[' % name)
        for row_index, row in enumerate(rows):
            text = json.dumps(row, ensure_ascii=False, separators=(",", ":"))
            lines.append("  " + text + ("," if row_index < len(rows) - 1 else ""))
        lines.append("]" + ("," if index < len(names) - 1 else ""))
    lines.append("},")
    lines.append('"sequences":' + json.dumps(data["sequences"], separators=(",", ":")))
    lines.append("}")
    path.write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")


def main():
    raw = json.loads(SEED.read_text(encoding="utf-8"), parse_float=Decimal)
    check_float_round_trip(raw)
    data = to_float(raw)
    tables = data["tables"]

    for name, rows in tables.items():
        if name in UNSHIFTED_TABLES:
            continue
        for row in rows:
            for key in list(row):
                row[key] = shift_value(row[key])

    for row in tables["condicion_crediticia"]:
        if (row["dia_corte"], row["dia_pago"]) != (SEED_CUTOFF_DAY, SEED_PAYMENT_DAY):
            fail("unexpected seed cycle for condition " + row["id_condicion"])
        row["dia_corte"], row["dia_pago"] = EXPO_CUTOFF_DAY, EXPO_PAYMENT_DAY

    for row in tables["corte"]:
        if datetime.fromisoformat(row["fecha_hora_corte"]).day != EXPO_CUTOFF_DAY:
            fail("cut-off not on day %d: %s" % (EXPO_CUTOFF_DAY, row["fecha_hora_corte"]))
        if date.fromisoformat(row["fecha_pago"]).day != EXPO_PAYMENT_DAY:
            fail("payment date not on day %d: %s" % (EXPO_PAYMENT_DAY, row["fecha_pago"]))
    for row in tables["cuota"] + tables["financiamiento"]:
        due = row.get("fecha_vencimiento") or row.get("fecha_primer_pago")
        if date.fromisoformat(due).day != EXPO_PAYMENT_DAY:
            fail("instalment date not on day %d: %s" % (EXPO_PAYMENT_DAY, due))

    print("Adding CLI-005:")
    add_luis(tables)
    write_json(data, EXPO)
    print("Wrote", EXPO)


if __name__ == "__main__":
    main()
