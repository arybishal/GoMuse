# GoMuse Office Workflow Plan — Human Nature Jasto

Bishal ko idea (2026-12-22): office jasto natural workflow.
Boss le group ma msg garesi sabai lai individual msg jancha.
Boss le "sabai le Manager lai report gara" bhanesi sabai le Manager lai report garchhan.
Yastai-yastai, human nature jasto.

## Sacho limit pahila

Muse ko official API chhaina jasle app lai timro account bata auto message pathauna dinchha.
Lukera auto-send/scrape garda account suspend ko risk chha — tyo bato ma jadainau.
Tesaile flow **guided manual** ho: app le sabai tayar garchha, kaslai ke jane, kasle kaslai report garne,
animation kasto hune — timile harek staff ma "Slot khola → paste/send → jawaf hala" matra garne.
Manual mode default: timro message jastako testai jancha, template thapdaina.

## Office ko manche haru (level)

- **Boss** (1 jana): thulo nirnaya, broadcast, final approve.
- **Manager** (1 jana): kaam baadne, report jamma garne, Boss lai result dine.
- **Staff** (baki): afno kaam garne, ek-arka sanga kura garne, report dine.

Level staff edit bata chhana milchha. Boss/Manager nabhaye app le sodhchha kaslai banaune.

## Workflow — 7 stage, office jasto

### Stage 1 — Meeting suru / Boss broadcast
- Boss le group ma msg lekhchha (meeting ko bishaya/kaam).
- Tyo msg **sabai staff lai individual** tayar hunchha — harek ko card: "Slot khola + copy".
- Pixel Office: sabai meeting room table waripari baschhan, Boss head seat, bolne ko bubble.
- Staff le jawaf (bujheko/prashna) thread ma baschha, afno name bata.

### Stage 2 — Staff group msg
- Kunai ek staff le group ma msg garna sakchha (pathaune staff chhana).
- Tyo msg **sabai aru staff lai** jancha, harek le jawaf dina sakchha.
- Animation: bolne staff ubhiyera haat uthauchha, aru sunchhan.

### Stage 3 — Manager kaam baadne
- Manager le harek staff lai **afno-afno kaam** dinchha (role anusar alag-alag lekha).
- Harek staff ko kaam card: kaam, status (Tayar/Pathako/Gardai/Report aako).
- Animation: meeting sakiyo, sabai afno desk farkinchhan, typing suru.

### Stage 4 — Kaam + staff-staff kura
- Staff afno desk ma basera computer chalaunchha (typing animation, monitor blink).
- Ek staff le arko staff lai direct msg garna sakchha (pathaune → paune chhana),
  sahayog/prashna ko lagi. Jawaf thread ma duwai ko name sahit baschha.
- Kaam nabhako staff: lounge sofa, kitchen coffee, arko sanga kura — human jasto.

### Stage 5 — Report (Boss ko nirdeshan anusar)
- Boss le "sabai le Manager lai report gara" bhanesi stage khulchha:
  harek staff ko report **Manager lai** jancha (Manager ko slot ma paste garne card).
- Manager le sabai report padhera **final result** tayar garchha.
- Animation: staff haru Manager ko desk najik gayera report dinchhan, palo-palo.

### Stage 6 — Boss result + approve
- Final result Boss lai jancha. Boss approve = kaam **Done**.
- Approve nabhaye Boss le feri msg garchha, Stage 1 bata naya round.

### Stage 7 — Meeting sakiyo
- Sabai afno desk/lounge farkinchhan. Thread ma purai record baschha:
  broadcast, group msg, kaam baadeko, staff kura, report, result, approve.

## App ma kasari dekhchha

- Group thread mathi **stage bar**: 1 Broadcast · 2 Group msg · 3 Kaam baadne ·
  4 Kaam/Kura · 5 Report · 6 Result · 7 Sakiyo. Ahile ko stage highlight.
- Harek stage ma chahine button matra dekhchha (confuse hudaina):
  - "Boss broadcast lekha" / "Staff bata msg" / "Manager: kaam baada" /
    "Staff lai msg" / "Manager lai report" / "Boss lai result" / "Approve = Done"
- Harek message ko tala staff card haru: kaslai gayo, status, Slot khola + copy, Jawaf hala.
- Pixel Office animation stage anusar afai badlinchha (meeting/desk/report).
- Monitor ma stage + kasle ke gariraheko dekhchha.

## Niyam haru (human nature)

- Boss ko msg sabai lai individual jancha, group ma record baschha.
- Report sadhai Manager hudai Boss samma jancha, sidhai hoina (Boss le bhaneko bela bahek).
- Staff-staff kura khula chha, tara kaam ko report Manager lai nai.
- Ek jana bolne bela aru sunchhan (animation + palo).
- Kaam chha = desk ma typing. Kaam chhaina = lounge/kitchen/kura. Meeting = meeting room.

## Banाउने kram

1. **v0.4.4** — nav bar full-width bottom fix + yo workflow ko stage bar + Stage 1-6 button/card.
2. **v0.4.5** — animation stage sanga ajha milne (report palo, meeting bolne palo), Monitor stage.
3. **Pachhi** — Agent Talk API (Gemini/Claude/ChatGPT key) ma yahi workflow full auto;
   Muse official access aaye Muse staff pani auto.
