# GoMuse Group Chat Plan — account-account chat + group chat

Bishal ko mag (2026-12-22): auta Muse account arko account sanga chat garna milne, group chat garna milne option. Kasari implement garne plan.

## Sacho kura pahila (honest limit)

- Muse ko kunai documented public API chhaina jasle third-party app lai personal Muse account login garera message pathauna/jawab padhna dinchha.
- WebView bhitra JavaScript injection garera auto-send / reply scrape garne bato ma account limit/suspend ko risk chha, ra page change hune bittikai tutchha. Yo bato plan ma chhaina.
- Tesai le group chat 3 taha ma banchha: (1) ahile milne surakshit relay, (2) API model haru ko real auto group chat, (3) Meta le official access diye pachi full auto Muse group chat.

## Taha 1 — Muse Talk Relay Group Chat (ahile, v0.4)

Goal: group chat jasto anubhav, tara harek message Bishal ko haat bata jancha (account safe).

### Screen / UX
- Muse Talk = group room: mathi office name, member chip haru (staff avatar + name + login status), tala message thread, composer.
- 1-to-1 chat: staff card bata "Chat gara" — tyo staff matra bhako room.
- Group banaune: "Naya group" → name + member chhana (2+ staff) → room save.
- Composer ma: message lekha, kaslai pathaune chhana (sabai / ek jana / role anusar), "Pathauna tayar gara" button.
- Turn system: Round 1, Round 2... harek round ma kasle bolne palo dekhchha (Polling tab sanga jodne).

### Kasari kaam garchha (relay flow)
1. Bishal group ma message lekchha, udaharan: "Yo app ko lagi logo idea deu, harek le afno bichar deu."
2. App le harek member ko lagi tayar prompt banauchha — group ko context, aghillo message haru, tyo staff ko role/responsibility sahit.
3. "Slot khola" thichda tyo staff ko login slot khulchha, prompt clipboard ma copy bhaisakeko hunchha. Bishal paste garera send garchha.
4. Jawab aayepachi Bishal copy garera GoMuse ma farkinchha — app le "jawab halne" box dekhauchha, paste garda message tyo staff ko name bata thread ma baschha.
5. Arko staff ko palo — usko prompt ma aghillo staff ko jawab pani context ma jancha. Yasari account haru ek-arka ko kura padhera jawaf dinchan, sanchai group discussion jasto.
6. Round sakiyepachi "Final report" — sabai jawaf ek thau ma summary format ma, copy/share garna milne.

### Data model (local, phone mai)
- Room: id, name, member staff id haru, created date.
- Message: id, room id, sender (Bishal / staff id / system), text, round number, status (tayar / pathako / jawaf aako), time.
- Prompt template: role + group context + last N message + instruction ("chhoto jawaf deu, aru ko bichar ma thap gara").
- Sabai local storage, backup/export JSON option.

### Kaam ko baadfaad (responsibility)
- Staff ko role anusar auto-suggestion: design ko kura → designer staff pahila, code → developer staff.
- Approval tab: final nirnaya Bishal le approve garepachi matra "done" mark.

## Taha 2 — Agent Talk Real Auto Group Chat (v0.5, API key bata)

- Muse / Gemini / ChatGPT / Claude official API bata — Bishal ko afnai API key, phone ko secure storage ma.
- Yo group chat purai auto: message pathaune bittikai model haru palo-palo jawaf dinchan, ek-arka ko jawaf padhchan, round/turn/token/cost estimate dekhchha.
- Muse account haru sangai eutai room ma API model pani member banauna milne (hybrid room: relay staff + auto model).
- API key kahile pani GitHub/chat ma jadaina, app bhitra matra.

## Taha 3 — Official Muse Access (bhabisya)

- Meta le Muse ko lagi official API / account connection / Muse Network jasto bato kholyo bhane, Taha 1 ko relay lai tyahi ma jodne — UX ustai, tara copy-paste hatne, full auto hune.
- Ahile ko design tehi bhayera baneko chha: room/message/round model pachhi pani ustai kaam lagchha.

## Implement garne kram

1. v0.3.5: Social tab blank fix + staff data farkaune check (ahile ko problem).
2. v0.4.0: Muse Talk Relay Group Chat — room, member, thread, prompt tayar, slot khola + copy, jawaf halne, round, final report. 1-to-1 chat pani yahi ma.
3. v0.4.1: Polling/Approval/Skill/Statistik tab haru real data sanga.
4. v0.5.0: Agent Talk API group chat (key halne screen sahit).
5. Pachhi: official access aaye full auto.

## Test (Bishal le garne)

- 2 Muse account 2 slot ma login, duwai separate session baschha ki.
- Group banaera 1 round relay: prompt copy → slot ma paste/send → jawaf copy → thread ma basyo ki.
- Dosro staff le pahilo ko jawaf padhera jawaf diyo ki (context gayo ki).

## Boss → Manager → Staff workflow (Bishal, 2026-12-22)

- Hierarchy: Boss (Bishal) → Manager (chhaneko staff) → Staff haru. Staff ko pad (level) chhana milne: Boss / Manager / Staff.
- Boss le thulo kaam dinchha: "Yo kaam gara, sab lai baada."
- Manager ko prompt: kaam lai sano-sano bhag ma baadne, harek staff ko role anusar kasle ke garne list banaune.
- App le Manager ko baadfaad bata harek staff ko lagi chhuttai task prompt tayar garchha (relay: slot khola, paste/send, jawaf thread ma).
- Staff haru ek-arka sanga kura garna milne: group thread ma sabai jawaf context ma jancha, arko round ma ek-arka ko kaam ma comment/thap garna milchha. 1-to-1 chat pani.
- Manager le sabai report jamma garera final report Boss lai dinchha (Manager prompt: sabai jawaf padhera summary + ke baki chha).
- Boss le approve garepachi kaam Done. Monitor ma kasle ke garyo dekhchha.
