#!/usr/bin/env python3
"""Verify the frozen first-three-sector selection without reading any photometry."""
import csv
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent


def read_tsv(name):
    with (HERE/name).open(newline="") as src:
        return list(csv.DictReader(src, delimiter="\t"))


def need(test, detail):
    if not test:
        raise ValueError(detail)


def main():
    pool=read_tsv("kotlin-coherent-control-pool.tsv")
    actual=read_tsv("kotlin-coherent-control-products.tsv")
    audit=json.loads((HERE/"kotlin-coherent-control-metadata.json").read_text())
    need(set(audit)=={r["tic"] for r in pool}, "Changed target pool")
    expected=[]
    omitted=[]
    for target in pool:
        tic=target["tic"]
        ledger=audit[tic]
        response=ledger["raw_response"]
        page = response["paging"]
        data = response["data"]
        # The complete empty response uses page=0, not page=1.
        complete = (page["page"], page["pagesFiltered"]) == ((1,1) if data else (0,0))
        need(response["status"]=="COMPLETE" and complete and len(data)==page["rowsFiltered"]==page["rows"],
             f"Incomplete CAOM response: {tic}")
        rows={}
        for product in response["data"]:
            need(product["target_name"]==tic and product["obs_collection"]=="TESS" and product["provenance_name"]=="SPOC",
                 f"Wrong metadata identity: {tic}")
            url=product["dataURL"]
            if product["t_exptime"]!=120 or not (url.startswith("mast:TESS/product/") and url.endswith("-s_lc.fits")):
                continue
            sector=product["sequence_number"]
            need(sector not in rows, f"Ambiguous duplicate SPOC sector: {tic} {sector}")
            rows[sector]=url.split("/")[-1]
        sectors=sorted(rows)
        need(sectors==ledger["eligible_sectors"], f"Changed coverage declaration: {tic}")
        selected=sectors[:3] if len(sectors)>=3 else []
        need(selected==ledger["selected_sectors"], f"Not earliest complete triplet: {tic}")
        if not selected:
            need(ledger["metadata_disposition"]=="NO_THREE_SPOC_PRODUCTS", f"Omission reason differs: {tic}")
            omitted.append(tic)
        else:
            need(ledger["metadata_disposition"]=="SELECTED", f"Selection reason differs: {tic}")
            for i,s in enumerate(selected):
                expected.append((tic,str(s),"120",target["band"],target["durations"],
                                 "HOLDOUT" if i==2 else f"DISCOVERY_{i+1}",rows[s]))
    fields=("tic","sector","cadence","band","durations","role","file")
    need(expected==[tuple(r[k] for k in fields) for r in actual], "Frozen manifest and official metadata differ")
    print(f"KOTLIN_CONTROL_COHORT_PASS products={len(expected)} targets={len(expected)//3} "
          f"metadata_excluded={','.join(omitted)}")


if __name__ == "__main__":
    main()
