# Огород — запросы для Gemini (Nano Banana Pro)

Сработал запрос «фетровая аппликация, 8 предметов, строго спереди» (лист 1). Первые попытки с 20 предметами
дали книжную иллюстрацию — `rejected/`.

Порядок: новый чат, модель Pro, прикрепить `art-src/refs/style-ref-1.png`, отправить «Запрос 1». Дальше в том же чате —
продолжения по 8 предметов. Каждый лист — `sheet-N.jpg` по порядку.

## Запрос 1 (лист 1 — готов)

```
Copy the exact craft technique of the attached image. It is felt appliqué: every part of an object is a separate
piece of thick coloured felt with a soft fuzzy fibre texture, slightly raised; details (leaves, windows, stripes,
patches) are smaller felt pieces sewn or glued on top, with visible stitches and a tiny soft shadow under each layer.
Each finished object is glued onto cream paper that is cut out around it, leaving a thin cream border along the whole
outline. Shapes are chunky, rounded and simplified, like a children's felt craft. Warm saturated colours: orange,
mustard, rose, warm leaf greens, chocolate brown. Every object is seen strictly from the front like a flat facade,
no perspective, no top or side visible, standing on a flat base.

Make 8 new objects in this technique for a vegetable garden, in a grid of 2 rows x 4 columns, large, with lots of
empty space between them. Plain flat cream background, no shadows on the background, no text.

1. cottage made from a giant pumpkin, round door, two windows, small chimney
2. cottage made from a giant cabbage
3. tower made from a giant onion with a little window
4. giant broccoli tree
5. giant cauliflower bush
6. wooden cart full of carrots and beetroots, seen from the side
7. rain barrel with a tap
8. row of three cabbages on a strip of soil
```

## Продолжения (в том же чате)

Лист 2:
```
Perfect, exactly this technique. Same rules: 8 new objects, 2 rows x 4 columns, strictly front view, chunky shapes,
no thin parts, thin cream border, plain cream background, no shadows on the background, no text.

1. row of three carrots in a strip of soil, big leafy tops
2. row of beetroots in a strip of soil
3. tomato bush tied to a thick wooden stake, red tomatoes
4. strawberry bed with berries and white flowers
5. eggplant bush with purple fruits
6. pepper bush with red and yellow peppers
7. giant zucchini lying on the ground with a yellow flower
8. pumpkin patch: three pumpkins with big leaves
```

Лист 3:
```
Same technique and rules, 8 new objects:
1. clump of corn stalks with cobs, chunky leaves
2. row of onions and garlic in soil
3. row of frilly lettuces, green and red
4. row of radishes in soil
5. potato plant with a heap of dug-up potatoes
6. rhubarb clump with red stems
7. clay pot with dill and parsley
8. blackcurrant bush with berry clusters
```

Лист 4:
```
Same technique and rules, 8 new objects:
1. small cottage with a roof of giant leeks
2. cottage made from a giant red tomato
3. simple wooden garden shed, front view
4. watering can, side view
5. wooden crate of tomatoes, front view
6. wicker basket of cucumbers
7. bee house on a post
8. wooden sign on a post with a felt carrot on it
```

Лист 5:
```
cl
```

## Если не получилось

- Стиль уплыл в плоскую иллюстрацию → новый чат, «Запрос 1» со своим списком из 8.
- Предмет в перспективе (виден верх или бок ящика) → «strictly front view like a flat facade».
- Тонкие палочки и дырки → «chunky, no thin parts, no holes».

## Итог 03.12.2026

Годные листы: sheet-1, sheet-2, sheet-6, sheet-7 — целиком; sheet-3 — лук, салат, редис, ревень, смородина (кукуруза —
есть лучше в sheet-7). sheet-4 и sheet-5 ушли в реализм — не берём (лучшие вещи переделаны в sheet-6/7).
Рабочий приём: каждый лист — новый чат, образцы `refs/style-ref-1.png` + лучший фетровый лист, в тексте «wood, metal and
wicker are ALSO felt». Не доделан лист «домик-помидор, башня-морковка, горшок с зеленью, картошка, стручок гороха, колонка,
куча урожая, рассада» (запрос выше в истории Gemini «Felt Art Request») — бесплатный лимит кончился.
