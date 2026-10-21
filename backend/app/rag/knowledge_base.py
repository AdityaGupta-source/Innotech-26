"""
Official regulatory knowledge base for RAG product authenticity verification in India.
Contains factual standards, certification rules, testing bodies, and official verification methods.
Prevents LLM hallucination by grounding checks strictly on official regulatory frameworks.
"""

from dataclasses import dataclass
from typing import List, Optional


@dataclass(frozen=True)
class RegulatoryStandard:
    domain_id: str
    product_category: str
    official_body: str
    mandated_mark_or_certificate: str
    is_certificate_mandatory: bool
    official_verification_method: str
    verification_portal_or_app: str
    key_authentication_features: List[str]
    seller_interrogation_questions: List[dict]
    red_flags: List[str]
    consumer_rights_note: str


OFFICIAL_STANDARDS = [
    RegulatoryStandard(
        domain_id="pashmina_kashmir",
        product_category="Kashmiri Pashmina / Cashmere / Kani Shawls",
        official_body="Geographical Indications (GI) Registry of India & IICT Srinagar (PTQCC)",
        mandated_mark_or_certificate="GI (Geographical Indication) Secure Hologram Label / IICT Micro-QR Label",
        is_certificate_mandatory=True,
        official_verification_method=(
            "Scan the secure micro-QR code etched on the GI label using a smartphone or verify "
            "the unique alphanumeric code at the official PTQCC portal (craftscounciljk.org / iict.org). "
            "GI-certified Pashmina must be spun from Changthangi goat wool under 16 microns and hand-woven."
        ),
        verification_portal_or_app="https://craftscounciljk.org or https://iict.org",
        key_authentication_features=[
            "Laser-engraved secure GI label sewn into the shawl with micro-optical QR code",
            "Fineness below 16 microns (feels weightless and warm, not plastic or synthetic)",
            "Irregular weave pattern under magnifying glass (sign of authentic handloom, not machine weave)",
            "No glossy nylon shine or static electricity when rubbed",
        ],
        seller_interrogation_questions=[
            {
                "question": "Does this shawl have the official GI registration label with the micro-QR code from IICT Srinagar?",
                "expected_genuine_answer": "Yes, they will show the sewn-in secure GI label with a verifiable QR code.",
                "red_flag": "Seller says 'GI tag is only for export' or 'Tags cost extra' or 'This is pure without tag'.",
            },
            {
                "question": "Can you demonstrate the ring test or certify whether it is 100% Cashmere or blended with viscose/wool?",
                "expected_genuine_answer": "Genuine pure Pashmina easily passes through a small ring without snags and has a non-reflective, matte finish.",
                "red_flag": "Material feels slippery, cool to the touch, or creates static sparks (indicates synthetic/polyester blend).",
            },
            {
                "question": "Is this shawl spun and woven by hand or on a powerloom?",
                "expected_genuine_answer": "Hand-spun and hand-woven. The edges should show slight manual hand-weaving irregularity.",
                "red_flag": "Perfect uniform edges and back pattern matching identical machine runs (Machine-made Amritsar/Punjab synthetic copies).",
            },
        ],
        red_flags=[
            "Pashmina sold for under ₹3,000–₹4,000 (pure Pashmina takes weeks of hand weaving and raw cashmere is expensive)",
            "Fringes are perfectly machine-cut rather than naturally hand-knotted",
            "Burn test test sample smells like burnt paper or melting plastic (indicates viscose or polyester; pure wool/cashmere smells like burnt hair)",
            "Lacks GI logo or has a generic paper sticker claiming '100% Pashmina' without official laboratory credentials",
        ],
        consumer_rights_note="Selling machine-made or synthetic shawls as Kashmiri Pashmina or misuse of GI logo is a punishable offence under the Geographical Indications of Goods Act, 1999."
    ),
    RegulatoryStandard(
        domain_id="silk_sarees_fabrics",
        product_category="Silk Sarees & Fabrics (Mysore, Kanjeevaram, Banarasi, Tussar)",
        official_body="Silk Mark Organisation of India (SMOI), sponsored by Central Silk Board (Ministry of Textiles)",
        mandated_mark_or_certificate="Silk Mark Fusion Label / Holographic Tag with Unique Serial Number",
        is_certificate_mandatory=False,  # Silk Mark is voluntary certification of 100% natural silk
        official_verification_method=(
            "Look for the tamper-evident metallic/paper Silk Mark hangtag. Verify the unique alphanumeric code "
            "by sending SMS 'SMOI <UniqueCode>' to 9212425252 or by checking on silkmarkindia.com."
        ),
        verification_portal_or_app="https://silkmarkindia.com / SMS to 9212425252",
        key_authentication_features=[
            "High-security hologram with Butterfly logo and 'Pure Silk' insignia",
            "Unique serial numbered label assigned specifically to the authorized member/weaver",
            "Silk burn test: burns slowly, smells like charred hair/feathers, leaves dark crushable ash",
        ],
        seller_interrogation_questions=[
            {
                "question": "Is this saree tagged with the Silk Mark Organisation of India (SMOI) hologram label?",
                "expected_genuine_answer": "Yes, authentic silk retailers provide the authorized Silk Mark label with serial number.",
                "red_flag": "Seller claims 'It is Art Silk' (Artificial silk / polyester) or refuses to provide the SMOI tag.",
            },
            {
                "question": "Can I perform a burn test on an unpicked fringe thread?",
                "expected_genuine_answer": "Confident natural silk sellers will happily burn a loose thread end.",
                "red_flag": "Thread melts into a hard plastic bead or gives off sweet chemical odor (indicates polyester/nylon).",
            },
        ],
        red_flags=[
            "Sold as 'Kanjeevaram Silk' or 'Banarasi Silk' for ₹1,000–₹1,500 (genuine pure silk zari sarees cost significantly more)",
            "Absence of the authorized SMOI hologram tag when claiming 100% pure natural silk",
            "Fake Silk Mark labels with low quality printed sticker without holographic security foil",
        ],
        consumer_rights_note="Passing synthetic or art-silk as pure silk violates the Consumer Protection Act 2019."
    ),
    RegulatoryStandard(
        domain_id="gold_silver_jewellery",
        product_category="Gold & Silver Jewellery and Artifacts",
        official_body="Bureau of Indian Standards (BIS), Ministry of Consumer Affairs, Govt. of India",
        mandated_mark_or_certificate="BIS Hallmark with 6-digit alphanumeric HUID (Hallmark Unique Identification)",
        is_certificate_mandatory=True,  # Mandatory in India for gold jewellery since 2021
        official_verification_method=(
            "Use the official 'BIS CARE' mobile app (available on Google Play & App Store). "
            "Navigate to 'Verify HUID' and enter the 6-digit alphanumeric code engraved on the jewellery piece. "
            "The app will return jeweler registration, hallmarking center, item type, and date of hallmarking."
        ),
        verification_portal_or_app="BIS CARE App / https://www.bis.gov.in",
        key_authentication_features=[
            "BIS triangular logo stamp",
            "Purity mark (e.g., 22K916 for 22 Karat, 18K750 for 18 Karat, 14K585 for 14 Karat)",
            "6-digit alphanumeric laser-engraved HUID code unique to every individual piece",
        ],
        seller_interrogation_questions=[
            {
                "question": "Where is the 6-digit HUID laser engraved on this jewellery piece?",
                "expected_genuine_answer": "The jeweller will show the laser mark through a jeweler's 10x loupe containing the BIS logo, Karat purity, and 6-digit code.",
                "red_flag": "Jeweller claims 'HUID is not needed for small pieces' or 'Hallmarking will add 10% making charge'.",
            },
            {
                "question": "Will the tax invoice explicitly mention the 6-digit HUID and the net weight of gold?",
                "expected_genuine_answer": "Yes, legally compliant invoices must print the exact HUID code for each item.",
                "red_flag": "Rough slip/kaccha bill without HUID or claiming tax-free cash discount if HUID is omitted.",
            },
        ],
        red_flags=[
            "Jeweller refuses to let you verify the HUID code on the BIS CARE app before payment",
            "Old 4-mark hallmark without the 6-digit alphanumeric code (mandatory for all sales now)",
            "Markings look hand-punched, smudged, or irregular rather than clean laser engraved",
        ],
        consumer_rights_note="Under Hallmarking Regulations 2021, selling un-hallmarked gold jewellery without HUID is strictly illegal in India."
    ),
    RegulatoryStandard(
        domain_id="saffron_spices",
        product_category="Kashmir Saffron (Kesar) & High-Value Spices",
        official_body="India International Kashmir Saffron Trading Centre (IIKSTC) & Spices Board of India / FSSAI",
        mandated_mark_or_certificate="GI Tag Registration with IIKSTC Quality Hologram & Agmark Grade 1 / FSSAI License",
        is_certificate_mandatory=True,
        official_verification_method=(
            "Inspect the packaging for the GI registration emblem, IIKSTC QR authentication code, and 14-digit FSSAI number. "
            "Perform the warm water test: authentic saffron filaments release a golden-yellow hue slowly over 10-15 minutes, "
            "and the threads remain intact and red. Artificial colored corn silk turns water instant red and turns pale/mushy."
        ),
        verification_portal_or_app="https://iikstc.org / https://foscos.fssai.gov.in",
        key_authentication_features=[
            "GI-certified packaging with airtight security seal and lot number from IIKSTC Pampore",
            "Stigmas are trumpet-shaped, flared at the tip, deep red with a hint of orange-yellow base",
            "Pungent, sweet-herbal aroma with a distinct bitter taste (never sweet to taste)",
            "Slow release of clear golden-yellow dye in water or milk, not immediate artificial red",
        ],
        seller_interrogation_questions=[
            {
                "question": "Is this Mongra saffron GI-tagged and certified by the IIKSTC lab at Pampore?",
                "expected_genuine_answer": "Yes, authentic Kashmir saffron comes in sealed packs with IIKSTC batch certification.",
                "red_flag": "Sold loose from open plastic bags or unbranded glass containers claiming 'freshly plucked from fields'.",
            },
            {
                "question": "Can I place 2 threads in warm water to check the color release rate?",
                "expected_genuine_answer": "Seller readily agrees; the water turns rich golden yellow slowly while filaments stay red.",
                "red_flag": "Water immediately turns deep blood-red or dark crimson and threads dissolve/discolor (dyed corn silk/horsehair).",
            },
        ],
        red_flags=[
            "Price too good to be true: pure Kashmiri Mongra saffron costs ₹250–₹400+ per gram; anything for ₹50–₹100/gram is adulterated",
            "Threads taste sweet (adulterated with sugar syrup or glycerin to increase weight)",
            "Moist or greasy texture when pressed between fingers",
            "No 14-digit FSSAI license number on the container",
        ],
        consumer_rights_note="Food Safety and Standards Act (FSSAI) prohibits adulteration or artificial coloring in saffron."
    ),
    RegulatoryStandard(
        domain_id="electronics_mobile",
        product_category="Smartphones, Smartwatches, Powerbanks & Branded Electronics",
        official_body="Department of Telecommunications (DoT) / CEIR & Bureau of Indian Standards (BIS CRS)",
        mandated_mark_or_certificate="BIS CRS 'R-Number' (R-XXXXXXXX) & CEIR KYM (Know Your Mobile) IMEI Verification",
        is_certificate_mandatory=True,
        official_verification_method=(
            "1. For phones: Dial *#06# to get 15-digit IMEI. Verify status via DoT CEIR portal or SMS 'KYM <15 digit IMEI>' to 14422. "
            "It confirms manufacturer, brand, model, and blacklisted/stolen status. "
            "2. For chargers/adapters/batteries: Check BIS CRS label with R-number and verify at bis.gov.in/index.php/standard-marking/crs/."
        ),
        verification_portal_or_app="https://ceir.gov.in / SMS 'KYM <IMEI>' to 14422 / https://www.crsbis.in",
        key_authentication_features=[
            "Valid 15-digit IMEI registered with CEIR matching on device screen, box label, and invoice",
            "BIS CRS symbol with R-number (e.g. R-41000000) on power adapter and device backplate",
            "Official manufacturer warranty valid upon serial registration on official brand site (Apple, Samsung, etc.)",
        ],
        seller_interrogation_questions=[
            {
                "question": "Can I verify the IMEI on the DoT CEIR portal (KYM 14422) and check brand warranty online before paying?",
                "expected_genuine_answer": "Yes, genuine sellers provide unopened box or display unit with clear IMEI/serial number.",
                "red_flag": "Seller refuses unboxing or says 'This is imported/refurbished, IMEI won't show on Indian portal'.",
            },
            {
                "question": "Does this product carry an official GST invoice eligible for manufacturer authorized warranty?",
                "expected_genuine_answer": "Provides GST invoice with serial number/IMEI that matches authorized service center database.",
                "red_flag": "Hands you handwritten receipt or claims 'No bill = 18% discount' (indicates gray-market or stolen device).",
            },
        ],
        red_flags=[
            "Refusal to let you dial *#06# to cross-reference IMEI against the outer packaging",
            "Brand name typos or altered font logos (e.g., 'Samzunc', 'Abble', 'SQNY')",
            "Operating system sluggishness, low-resolution screen, or Android skin masquerading as iOS",
            "Missing BIS CRS standard mark with valid 8-digit R-number on chargers",
        ],
        consumer_rights_note="Selling stolen, blacklisted, or counterfeit electronic devices is an offence under IPC and Indian Telegraph Act."
    ),
    RegulatoryStandard(
        domain_id="handicrafts_general",
        product_category="Handicrafts, Wood Carvings (Walnut wood, Brass, Stone)",
        official_body="Development Commissioner (Handicrafts), Ministry of Textiles & Craftmark",
        mandated_mark_or_certificate="Craftmark Certification / India Handloom Brand (Where applicable; mostly uncertified artisan work)",
        is_certificate_mandatory=False,  # Important: Do not hallucinate certificates where none exist!
        official_verification_method=(
            "Note: Most local artisanal woodcarvings and brassware do NOT have mandatory government certificates. "
            "Beware of sellers showing fake 'Archaeological Survey' or self-printed 'Govt Certified' laminated cards. "
            "Physical inspection: Authentic walnut wood has distinctive natural grain, natural wood fragrance, and manual "
            "chisel marks on close inspection. Cast resin or molded sawdust reproductions feel plastic and have identical mold seams."
        ),
        verification_portal_or_app="https://craftmark.org / https://handlooms.nic.in",
        key_authentication_features=[
            "Natural grain variance and visible chisel/carving variations (no two genuine hand carvings are identical)",
            "Authentic walnut wood is naturally dense, darkens naturally, and smells of wood oil, not synthetic varnish/paint",
            "Underneath or inside corners show tool marks rather than smooth injection-mold plastic seams",
        ],
        seller_interrogation_questions=[
            {
                "question": "Is this carved from seasoned solid walnut wood or molded resin / compressed MDF board?",
                "expected_genuine_answer": "Seller will show wood end-grain, natural knot variations, and explain the carving tradition.",
                "red_flag": "Weight feels unnaturally light (compressed MDF) or unnaturally heavy like cold resin, with mold seam lines.",
            },
            {
                "question": "Can I see two pieces of the same design to check for hand-carved individuality?",
                "expected_genuine_answer": "Two hand-carved pieces will always have subtle differences in depth, strokes, and leaf details.",
                "red_flag": "Two pieces have 100% microscopically identical lines and details (indicates machine CNC or mold casting).",
            },
        ],
        red_flags=[
            "Seller displays a fancy laminated 'Govt Authentication Certificate' for ordinary souvenir carvings (often fake)",
            "Chemical paint or plastic smell rather than genuine seasoned walnut timber smell",
            "Price claims antique 100-year-old heritage wood sold casually to tourists",
        ],
        consumer_rights_note="Do not pay premium prices for self-printed 'authenticity certificates' that have no official accreditation."
    ),
]


def retrieve_standards_for_product(product_name: str, category: str = "", seller_claim: str = "") -> RegulatoryStandard:
    """
    RAG retriever: Matches product information to the most accurate regulatory standard.
    Returns the grounded regulatory standard. If no specific category matches, returns handicrafts/general
    with strict instructions not to hallucinate nonexistent certificates.
    """
    text_corpus = f"{product_name} {category} {seller_claim}".lower()

    if any(k in text_corpus for k in ["pashmina", "cashmere", "kani", "shawl", "chamba", "stole"]):
        return OFFICIAL_STANDARDS[0]
    elif any(k in text_corpus for k in ["silk", "saree", "sari", "kanjeevaram", "kanchipuram", "banarasi", "tussar", "mysore silk"]):
        return OFFICIAL_STANDARDS[1]
    elif any(k in text_corpus for k in ["gold", "silver", "diamond", "jewellery", "jewelry", "ring", "necklace", "bangle", "hallmark", "huid"]):
        return OFFICIAL_STANDARDS[2]
    elif any(k in text_corpus for k in ["saffron", "kesar", "zafran", "spice", "honey", "shilajit"]):
        return OFFICIAL_STANDARDS[3]
    elif any(k in text_corpus for k in ["phone", "mobile", "iphone", "samsung", "watch", "smartwatch", "electronics", "charger", "airpod", "headphone"]):
        return OFFICIAL_STANDARDS[4]
    else:
        # Default to general artisan/handicrafts where certificates are usually voluntary/non-mandatory
        return OFFICIAL_STANDARDS[5]
