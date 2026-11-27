from __future__ import annotations

import io
from datetime import date

from reportlab.lib import colors
from reportlab.lib.pagesizes import A4
from reportlab.lib.styles import ParagraphStyle, getSampleStyleSheet
from reportlab.lib.units import mm
from reportlab.platypus import Paragraph, SimpleDocTemplate, Spacer, Table, TableStyle

from app.schemas import NocGenerateRequest


def generate_noc_pdf(req: NocGenerateRequest) -> bytes:
    """Generate a formal, ready-to-sign Property Owner NOC PDF for FSSAI Basic Registration."""
    buffer = io.BytesIO()
    doc = SimpleDocTemplate(
        buffer,
        pagesize=A4,
        leftMargin=22 * mm,
        rightMargin=22 * mm,
        topMargin=20 * mm,
        bottomMargin=20 * mm,
        title="No Objection Certificate - FSSAI Registration",
    )

    styles = getSampleStyleSheet()
    title_style = ParagraphStyle(
        "NocTitle",
        parent=styles["Heading1"],
        fontSize=16,
        leading=20,
        alignment=1,
        textColor=colors.HexColor("#0F766E"),
        spaceAfter=4 * mm,
    )
    subtitle_style = ParagraphStyle(
        "NocSubtitle",
        parent=styles["Normal"],
        fontSize=10,
        leading=14,
        alignment=1,
        textColor=colors.HexColor("#4B5563"),
        spaceAfter=8 * mm,
    )
    body_style = ParagraphStyle(
        "NocBody",
        parent=styles["Normal"],
        fontSize=11,
        leading=17,
        textColor=colors.HexColor("#111827"),
        spaceAfter=5 * mm,
    )
    label_style = ParagraphStyle(
        "NocLabel",
        parent=styles["Normal"],
        fontSize=10,
        leading=14,
        textColor=colors.HexColor("#374151"),
    )

    full_address_parts = [req.premises_address.strip()]
    if req.district.strip():
        full_address_parts.append(req.district.strip())
    if req.state.strip():
        full_address_parts.append(req.state.strip())
    if req.pincode.strip():
        full_address_parts.append(f"PIN: {req.pincode.strip()}")
    full_address = ", ".join(p for p in full_address_parts if p)

    today_str = date.today().strftime("%d-%m-%Y")

    story = [
        Paragraph("NO OBJECTION CERTIFICATE (NOC)", title_style),
        Paragraph("For FSSAI Basic Registration (Form A) — Food Business Premises", subtitle_style),
        Paragraph(f"<b>Date:</b> {today_str}", body_style),
        Paragraph(
            "<b>To,</b><br/>"
            "The Designated Officer / Registering Authority,<br/>"
            "Food Safety and Standards Authority of India (FSSAI),<br/>"
            f"{req.state.strip() or 'Tamil Nadu'}.",
            body_style,
        ),
        Spacer(1, 3 * mm),
        Paragraph("<b>Subject:</b> No Objection Certificate for using premises for Food Business Registration.", body_style),
        Paragraph(
            f"I, <b>{req.property_owner_name.strip()}</b> ({req.owner_relationship.strip()}), "
            f"am the lawful owner / authorised possessor of the premises situated at:<br/>"
            f"<b>{full_address}</b>.",
            body_style,
        ),
        Paragraph(
            f"I hereby state that I have <b>NO OBJECTION</b> to <b>{req.applicant_name.strip()}</b> "
            f"carrying out small-scale / home-based food business operations under the name and style of "
            f"<b>{req.business_name.strip()}</b> from the above-mentioned premises, and obtaining an "
            f"FSSAI Basic Registration (Form A) at this address.",
            body_style,
        ),
        Paragraph(
            "This No Objection Certificate is issued in good faith for submission on the FSSAI FoSCoS portal "
            "along with the premises address proof.",
            body_style,
        ),
        Spacer(1, 10 * mm),
    ]

    sig_table = Table(
        [
            [
                Paragraph("<b>Property Owner Signature</b><br/><br/>___________________________", label_style),
                Paragraph("<b>Applicant Signature</b><br/><br/>___________________________", label_style),
            ],
            [
                Paragraph(
                    f"Name: {req.property_owner_name.strip()}<br/>Relation: {req.owner_relationship.strip()}",
                    label_style,
                ),
                Paragraph(
                    f"Name: {req.applicant_name.strip()}<br/>Business: {req.business_name.strip()}",
                    label_style,
                ),
            ],
        ],
        colWidths=[82 * mm, 82 * mm],
    )
    sig_table.setStyle(
        TableStyle(
            [
                ("VALIGN", (0, 0), (-1, -1), "TOP"),
                ("TOPPADDING", (0, 0), (-1, -1), 6),
                ("BOTTOMPADDING", (0, 0), (-1, -1), 6),
                ("BOX", (0, 0), (-1, -1), 0.5, colors.HexColor("#D1D5DB")),
                ("INNERGRID", (0, 0), (-1, -1), 0.5, colors.HexColor("#E5E7EB")),
            ]
        )
    )
    story.append(sig_table)

    doc.build(story)
    return buffer.getvalue()
