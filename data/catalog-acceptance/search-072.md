# Поиск по каталогу 0.72 · 19 декабря 2026

На NiamNiamTest выполнены 261 запрос к встроенному каталогу без личных записей. Список для проверки зафиксирован в [тестовых TSV](../../android/app/src/androidTest/assets). Позиции из CatalogAcceptanceTest получены с аргументом reportSearch=true. У каждого запроса одна заранее заданная карточка. Засчитывается её присутствие среди первых 100 результатов, отдельно проверяется первое место.

| Набор | До расширения | Карточка найдена | На первом месте |
|---|---:|---:|---:|
| Продукты | 50/50 | 50/50 | 50/50 |
| Блюда | 90/100 | 100/100 | 97/100 |
| Новые запросы RU и EN | — | 111/111 | 109/111 |

Обе исходные серии сохранены. [Предыдущие результаты](search-067.md) считали наличие совпадения. Все десять пропусков теперь дают нужную карточку на первом месте. Новая серия состоит из 99 русских и 12 английских запросов, часть переводов проверяет одно и то же блюдо.

## Время работы

В Upgrade072Test.measureBundledSearch после одного прогрева замерены три прохода по прежним 150 запросам. Замер включает фильтрацию и выбор первого результата без отрисовки. Разброс зависит от загрузки компьютера, по одному набору замеров нельзя судить об ускорении на телефоне.

| Версия | Загрузка данных | Три прохода, мс | Медиана, мс |
|---|---:|---|---:|
| 0.70 | не измерялась отдельно | 9 973 / 9 272 / 7 355 | 9 272 |
| 0.72 | 386 мс | 8 166 / 8 075 / 7 841 | 8 075 |

При одновременной сборке APK медиана для 0.72 была 11 992 мс, загрузка заняла 717 мс. В таблице приведён повторный замер без параллельной сборки.

## Проверка первых ответов

Для исходных 150 запросов первый ответ проверен по названию. Расхождения с эталоном у трёх блюд. У двух дополнительных запросов тоже есть несколько подходящих вариантов.

- «Суп гороховый» и «Лазанья с мясом» точно совпадают с общим названием. Эталоны уточняют мясо в супе и домашнюю рецептуру лазаньи.
- «Сырники» подходит для обоих вариантов. Запечённые идут раньше жареных при одинаковом приоритете.
- «буррито рисом» встречается во многих сочетаниях начинки. Первой показывается версия с сыром, а расчётная без сыра занимает место 14. Оба слова присутствуют в обоих названиях.
- «парфе» начинается одинаково у двух десертов. Сначала идёт вариант с фруктами, затем с греческим йогуртом и ягодами.

Для неоднозначных запросов сохранили общий порядок выдачи. КБЖУ по названию не проверяются. [Состав и метод расчёта](../CATALOG-SOURCES.md).

## Продукты

| Запрос | Первый результат | Позиция эталона | Эталон при расхождении |
|---|---|---:|---|
| Рис белый сухой | Рис белый длиннозёрный сухой / Rice, white, long grain, unenriched, raw | 1 | — |
| Рис белый варёный | Рис белый варёный без добавленного жира / Rice, white, cooked, no added fat | 1 | — |
| Гречка сухая | Гречка сухая · Макфа / Dry buckwheat groats · Makfa | 1 | — |
| Гречка варёная | Гречка варёная из обжаренной крупы / Buckwheat groats, roasted, cooked | 1 | — |
| Овсяные хлопья сухие | Овсяные хлопья сухие / Cereals, oats, regular and quick, not fortified, dry | 1 | — |
| Макароны сухие | Макароны сухие / Pasta, dry, enriched | 1 | — |
| Макароны варёные | Макароны варёные / Pasta, cooked | 1 | — |
| Картофель сырой | Картофель сырой с кожурой / Potatoes, flesh and skin, raw | 1 | — |
| Картофель варёный | Картофель варёный без кожуры и добавленного жира / Potato, boiled, from fresh, peel not eaten, no added fat | 1 | — |
| Морковь | Морковь сырая / Carrots, raw | 1 | — |
| Свёкла | Свёкла сырая / Beets, raw | 1 | — |
| Капуста белокочанная | Капуста белокочанная зелёная сырая / Green cabbage, raw | 1 | — |
| Огурец | Огурец сырой / Cucumber, raw | 1 | — |
| Помидор | Помидор сырой (томат) / Tomatoes, raw | 1 | — |
| Лук репчатый | Лук репчатый сырой / Onions, raw | 1 | — |
| Чеснок | Чеснок сырой / Garlic, raw | 1 | — |
| Перец сладкий | Перец сладкий зелёный сырой / Green bell pepper, raw | 1 | — |
| Кабачок | Кабачок жёлтый сырой / Summer squash, yellow, raw | 1 | — |
| Баклажан | Баклажан сырой / Eggplant, raw | 1 | — |
| Брокколи | Брокколи сырая / Broccoli, raw | 1 | — |
| Цветная капуста | Цветная капуста сырая / Cauliflower, raw | 1 | — |
| Яблоко | Яблоко сырое / Apple, raw | 1 | — |
| Банан | Банан сырой / Banana, raw | 1 | — |
| Апельсин | Апельсин сырой / Orange, raw | 1 | — |
| Груша | Груша сырая / Pear, raw | 1 | — |
| Клубника | Клубника сырая / Strawberries, raw | 1 | — |
| Виноград | Виноград сырой / Grapes, raw | 1 | — |
| Лимон | Лимон сырой / Lemon, raw | 1 | — |
| Куриная грудка сырая | Куриная грудка сырая без кожи и костей / Chicken, broiler or fryers, breast, skinless, boneless, meat only, raw | 1 | — |
| Куриная грудка запечённая | Куриная грудка запечённая без кожи / Chicken breast, baked, broiled, or roasted, skin not eaten, from raw | 1 | — |
| Бедро куриное запечённое с кожей | Бедро куриное запечённое с кожей / Chicken thigh, baked, broiled, or roasted, skin eaten, from raw | 1 | — |
| Бедро куриное запечённое без кожи | Бедро куриное запечённое без кожи / Chicken thigh, baked, broiled, or roasted, skin not eaten, from raw | 1 | — |
| Индейка сырая | Индейка сырая без кожи / Turkey, whole, meat only, raw | 1 | — |
| Говядина сырая | Говядина сырая (тазобедренная часть) / Beef, round, full cut, separable lean and fat, trimmed to 1/8" fat, choice, raw | 1 | — |
| Свинина сырая | Свинина сырая с жиром / Pork, fresh, composite of trimmed leg, loin, shoulder, and spareribs, (includes cuts to be cured), separable lean and fat, raw | 1 | — |
| Лосось сырой | Лосось сырой атлантический фермерский / Fish, salmon, Atlantic, farmed, raw | 1 | — |
| Минтай сырой | Минтай сырой / Fish, pollock, raw | 1 | — |
| Яйцо куриное | Яйцо куриное сырое / Eggs, Grade A, Large, egg whole | 1 | — |
| Молоко цельное | Молоко цельное / Milk, whole | 1 | — |
| Кефир | Кефир / Kefir | 1 | — |
| Творог 5% | Творог 5% рассыпчатый · Простоквашино / Quark 5% · Prostokvashino | 1 | — |
| Сметана 20% | Сметана 20% · Простоквашино / Sour cream 20% · Prostokvashino | 1 | — |
| Йогурт натуральный | Йогурт натуральный / Yogurt, NS as to type of milk, plain | 1 | — |
| Сыр твёрдый | Сыр твёрдый пармезан / Cheese, Parmesan, hard | 1 | — |
| Масло сливочное | Сливочное масло / Butter, NFS | 1 | — |
| Масло подсолнечное | Подсолнечное масло / Sunflower oil | 1 | — |
| Хлеб ржаной | Хлеб ржаной / Bread, rye | 1 | — |
| Хлеб пшеничный | Батон белый (хлеб пшеничный) / Bread, white, made from home recipe or purchased at a bakery | 1 | — |
| Фасоль варёная | Фасоль варёная из сухой без добавленного жира (сорт не уточнён) / Beans, from dried, NS as to type, no added fat | 1 | — |
| Чечевица варёная | Чечевица варёная из сухой без добавленного жира / Lentils, from dried, no added fat | 1 | — |

## Блюда

| Запрос | Первый результат | Позиция эталона | Эталон при расхождении |
|---|---|---:|---|
| Борщ с говядиной | Борщ с говядиной / Beef borscht | 1 | — |
| Борщ постный | Борщ постный с капустой и свёклой / Meatless cabbage and beet borscht | 1 | — |
| Щи из свежей капусты | Щи из свежей капусты / Fresh cabbage soup | 1 | — |
| Щи из квашеной капусты | Щи из квашеной капусты с говядиной / Sauerkraut shchi with beef | 1 | — |
| Солянка мясная | Солянка мясная с говядиной и колбасой / Meat solyanka with beef and cooked sausage | 1 | — |
| Рассольник с перловкой | Рассольник с перловкой и курицей / Rassolnik with pearl barley and chicken | 1 | — |
| Суп гороховый | Суп гороховый / Soup, split pea | 2 | Суп гороховый с мясом / Soup, split pea, with meat |
| Суп куриный с лапшой | Суп куриный с лапшой / Soup, chicken noodle | 1 | — |
| Суп грибной | Суп грибной с картофелем / Mushroom and potato soup | 1 | — |
| Суп чечевичный | Суп чечевичный / Soup, lentil | 1 | — |
| Суп фасолевый | Суп фасолевый / Soup, bean | 1 | — |
| Уха | Уха из трески на рыбном бульоне / Cod ukha with fish broth | 1 | — |
| Окрошка на кефире | Окрошка на кефире с варёной колбасой / Okroshka with kefir and cooked sausage | 1 | — |
| Свекольник холодный | Свекольник холодный на сметане с яйцом / Cold beet soup with sour cream and egg | 1 | — |
| Харчо с говядиной | Харчо с говядиной и рисом / Beef kharcho with rice | 1 | — |
| Чихиртма | Чихиртма (куриный суп с яичным желтком) / Chicken chikhirtma with egg yolk | 1 | — |
| Шурпа с бараниной | Шурпа с бараниной / Lamb shurpa | 1 | — |
| Суп томатный | Суп томатный / Soup, tomato | 1 | — |
| Суп тыквенный | Суп тыквенный / Soup, pumpkin | 1 | — |
| Суп-пюре из брокколи | Суп-пюре из брокколи / Cream of broccoli soup | 1 | — |
| Суп-пюре из грибов | Суп-пюре из грибов / Soup, cream of mushroom | 1 | — |
| Вареники с картофелем | Вареники с картофелем и луком / Potato and onion dumplings | 1 | — |
| Вареники с творогом | Вареники с творогом / Quark dumplings | 1 | — |
| Вареники с вишней | Вареники с вишней (отварные со сливочным маслом) / Boiled sour cherry vareniki with butter | 1 | — |
| Пельмени с говядиной | Пельмени с говядиной (отварные со сливочным маслом) / Boiled beef pelmeni with butter | 1 | — |
| Хинкали с говядиной и свининой | Хинкали с говядиной и свининой / Beef and pork khinkali | 1 | — |
| Манты с мясом | Манты с мясом / Steamed beef manty | 1 | — |
| Хачапури по-аджарски | Хачапури по-аджарски / Adjarian khachapuri | 1 | — |
| Лобиани | Лобиани / Georgian bean bread | 1 | — |
| Кубдари | Кубдари / Georgian meat bread | 1 | — |
| Чебурек с мясом | Чебурек с мясом (говядина) / Beef cheburek | 1 | — |
| Беляш с мясом | Беляш с мясом / Fried beef belyash | 1 | — |
| Самса с мясом | Самса с мясом / Puff pastry beef samsa | 1 | — |
| Пирожок печёный с капустой | Пирожок печёный с капустой и яйцом / Baked cabbage and egg hand pie | 1 | — |
| Пирожок печёный с картофелем | Пирожок печёный с картофелем и луком / Baked potato and onion hand pie | 1 | — |
| Шарлотка с яблоками | Шарлотка с яблоками (бисквитная с сахарной пудрой) / Apple sponge charlotte with powdered sugar | 1 | — |
| Сырники | Сырники запечённые из творога с мукой / Baked quark pancakes with flour | 2 | Сырники на сковороде / Pan-fried quark pancakes |
| Блины без начинки | Блины без начинки / Crepe, plain | 1 | — |
| Оладьи | Оладьи без добавок (панкейки) / Pancakes, plain | 1 | — |
| Драники | Драники (картофельные) / Potato pancake | 1 | — |
| Запеканка творожная | Запеканка творожная / Quark casserole | 1 | — |
| Лазанья с мясом | Лазанья с мясом / Lasagna with meat | 2 | Лазанья с мясом домашняя / Lasagna with meat, home recipe |
| Мусака с баклажанами | Мусака с баклажанами и говядиной / Eggplant and beef moussaka | 1 | — |
| Омлет из яиц с молоком | Омлет из яиц с молоком (запечённый) / Baked egg omelette with milk | 1 | — |
| Яичница глазунья | Яичница глазунья на растительном масле / Egg, whole, fried with oil | 1 | — |
| Каша овсяная на молоке | Овсяная каша на молоке без добавленного жира / Oatmeal, regular or quick, made with milk, no added fat | 1 | — |
| Каша гречневая с маслом | Каша гречневая с маслом сливочным / Buckwheat porridge with butter | 1 | — |
| Каша рисовая молочная | Каша рисовая молочная / Rice porridge with milk | 1 | — |
| Плов с курицей | Плов с курицей (с морковью и томатным пюре) / Chicken pilaf with carrot and tomato puree | 1 | — |
| Ризотто с грибами | Ризотто с грибами и пармезаном / Mushroom risotto with Parmesan | 1 | — |
| Паста болоньезе | Паста болоньезе с говядиной / Pasta Bolognese | 1 | — |
| Паста карбонара | Паста карбонара с беконом / Pasta carbonara with bacon | 1 | — |
| Спагетти с томатным соусом | Спагетти с томатным соусом / Spaghetti with tomato sauce | 1 | — |
| Макароны по-флотски | Макароны по-флотски с говяжьим фаршем / Navy-style pasta with ground beef | 1 | — |
| Голубцы с мясом и рисом | Голубцы с говядиной и рисом (с мясом) / Stuffed cabbage rolls with beef and rice | 1 | — |
| Котлета куриная | Котлета куриная в панировке / Chicken patty, breaded | 1 | — |
| Котлета говяжья | Котлета говяжья с луком / Beef patty with onion | 1 | — |
| Тефтели с рисом | Тефтели с рисом в томатном соусе / Porcupine balls with tomato-based sauce | 1 | — |
| Курица тушёная с овощами | Курица тушёная с овощами / Chicken stewed with vegetables | 1 | — |
| Куриное бедро запечённое | Бедро куриное запечённое с кожей / Chicken thigh, baked, broiled, or roasted, skin eaten, from raw | 1 | — |
| Говядина тушёная | Говядина тушёная (рагу) / Stew, beef | 1 | — |
| Гуляш из говядины | Гуляш из говядины с подливкой / Beef goulash | 1 | — |
| Бефстроганов | Бефстроганов из говядины / Beef stroganoff | 1 | — |
| Шашлык из свинины | Шашлык из свинины с овощами (без картофеля) / Pork shish kabob with vegetables, excluding potatoes | 1 | — |
| Шашлык из курицы | Шашлык из курицы с овощами / Chicken or turkey shish kabob with vegetables, excluding potatoes | 1 | — |
| Люля-кебаб из баранины | Люля-кебаб из баранины / Grilled minced lamb kebab | 1 | — |
| Чахохбили из курицы | Чахохбили из курицы с помидорами и кинзой / Chicken chakhokhbili with tomatoes and cilantro | 1 | — |
| Сациви из курицы | Сациви из курицы с грецкими орехами / Chicken satsivi with walnuts | 1 | — |
| Оджахури со свининой | Оджахури со свининой и жареным картофелем / Pork ojakhuri with fried potatoes | 1 | — |
| Чанахи с бараниной | Чанахи с бараниной / Georgian lamb and eggplant stew | 1 | — |
| Лобио из красной фасоли | Лобио из красной фасоли с грецкими орехами / Red kidney bean lobio with walnuts | 1 | — |
| Пхали из шпината | Пхали из шпината с грецкими орехами / Spinach pkhali with walnuts | 1 | — |
| Аджапсандали | Аджапсандали с баклажанами и сладким перцем / Ajapsandali with eggplant and sweet pepper | 1 | — |
| Рататуй | Рататуй / Ratatouille | 1 | — |
| Капуста тушёная | Капуста тушёная с морковью / Braised cabbage with carrots | 1 | — |
| Картофель жареный | Картофель жареный из свежего картофеля / Potato, home fries, from fresh | 1 | — |
| Картофель запечённый | Картофель запечённый без кожуры / Potato, baked, peel not eaten | 1 | — |
| Картофельное пюре | Картофельное пюре с молоком / Potato, mashed, from fresh, made with milk | 1 | — |
| Рыба жареная | Рыба жареная (вид не уточнён) / Fish, NS as to type, fried | 1 | — |
| Котлеты рыбные | Котлеты рыбные (вид рыбы не уточнён) / Fish, cake or patty | 1 | — |
| Лосось запечённый | Лосось запечённый или приготовленный под грилем / Fish, salmon, baked or broiled | 1 | — |
| Минтай тушёный | Минтай тушёный в томатном соусе / Pollock stewed in tomato sauce | 1 | — |
| Салат из морской капусты | Салат из морской капусты / Kelp salad | 1 | — |
| Салат оливье с колбасой | Салат оливье с колбасой и зелёным горошком / Olivier salad with cooked sausage and green peas | 1 | — |
| Винегрет | Винегрет с квашеной капустой / Beet and sauerkraut vinaigrette | 1 | — |
| Селёдка под шубой | Селёдка под шубой с маринованной сельдью / Layered beet and potato salad with pickled herring | 1 | — |
| Салат цезарь с курицей | Салат цезарь с курицей / Chicken Caesar salad | 1 | — |
| Греческий салат | Греческий салат без заправки / Greek Salad, no dressing | 1 | — |
| Салат из огурцов и помидоров | Салат из огурцов и помидоров с маслом и уксусом / Tomato and cucumber salad made with tomato, cucumber, oil, and vinegar | 1 | — |
| Салат из свёклы с чесноком | Салат из свёклы с чесноком и подсолнечным маслом / Beetroot salad with garlic and sunflower oil | 1 | — |
| Фасоль стручковая тушёная | Фасоль стручковая тушёная с томатами / Green beans stewed with tomatoes | 1 | — |
| Грибы жареные | Жареные грибы / Fried mushrooms | 1 | — |
| Капуста квашеная | Капуста квашеная / Sauerkraut | 1 | — |
| Баклажаны с орехами | Баклажаны с орехами (рулетики из запечённых баклажанов) / Baked eggplant rolls with walnuts | 1 | — |
| Сырники запечённые | Сырники запечённые из творога с мукой / Baked quark pancakes with flour | 1 | — |
| Пицца маргарита | Пицца Маргарита на пите / Margherita pizza on pita | 1 | — |
| Бутерброд с сыром | Бутерброд с сыром чеддер на белом хлебе / Cheese sandwich, cheddar cheese, on white bread | 1 | — |
| Бутерброд с маслом | Бутерброд с маслом (белый хлеб) / White bread with butter | 1 | — |
| Гречка с грибами | Гречка с грибами и луком / Buckwheat with mushrooms and onion | 1 | — |
| Булгур с овощами | Булгур с овощами (морковь, сладкий перец и лук) / Bulgur with carrot, sweet pepper and onion | 1 | — |

## Новые запросы RU и EN

| Запрос | Первый результат | Позиция эталона | Эталон при расхождении |
|---|---|---:|---|
| луком сельдью картофель | Картофель с сельдью и луком / Potatoes with herring and onion | 1 | — |
| морковью гречка свининой | Гречка со свининой и морковью / Buckwheat with pork and carrots | 1 | — |
| перловка грибами | Перловка с грибами и луком / Pearl barley with mushrooms and onions | 1 | — |
| каша тыквой пшенная | Пшённая каша с тыквой / Millet porridge with pumpkin | 1 | — |
| беконом картошка | Картошка с беконом и луком / Potatoes with bacon and onions | 1 | — |
| яйцом гречка | Гречка с яйцом и зеленью / Buckwheat with egg and parsley | 1 | — |
| изюмом свеклы орехами | Салат из свёклы с грецкими орехами и изюмом / Beet salad with walnuts and raisins | 1 | — |
| минский грибами | Салат Минский с квашеной капустой и грибами / Minsk potato salad with sauerkraut and mushrooms | 1 | — |
| картофельный яйцом огурцом | Салат картофельный с огурцом и яйцом / Potato salad with cucumber and egg | 1 | — |
| перловкой суп курицей | Суп с перловкой и курицей / Chicken and barley soup | 1 | — |
| суп гречневый | Гречневый суп с говядиной / Beef and buckwheat soup | 1 | — |
| ветчиной гороховый | Гороховый суп с ветчиной / Green pea and ham soup | 1 | — |
| свеклой салат капусты | Салат из капусты со свёклой / Cabbage and beet salad | 1 | — |
| яблоком морковный | Салат морковный с яблоком и сметаной / Carrot and apple salad with sour cream | 1 | — |
| редиса сметаной | Салат из редиса с яйцом и сметаной / Radish and egg salad with sour cream | 1 | — |
| ржаном сельдью | Бутерброд с сельдью на ржаном хлебе / Rye open sandwich with herring | 1 | — |
| чесноком творог | Творог с зеленью и чесноком / Quark with herbs and garlic | 1 | — |
| медом бананом творог | Творог с бананом и мёдом / Quark with banana and honey | 1 | — |
| сметаной вишней творог | Творог с вишней и сметаной / Quark with cherries and sour cream | 1 | — |
| финиками десерт | Творожный десерт с финиками и орехами / Quark dessert with dates and walnuts | 1 | — |
| ореховой грузинский | Грузинский салат с ореховой заправкой / Georgian cucumber and tomato salad with walnut dressing | 1 | — |
| свеклы пхали | Пхали из свёклы / Beet pkhali | 1 | — |
| стручковой пхали | Пхали из стручковой фасоли / Green bean pkhali | 1 | — |
| орехами курицей салат | Салат с курицей и грецкими орехами / Chicken salad with walnuts | 1 | — |
| таратор | Холодный суп таратор / Tarator cold cucumber soup | 1 | — |
| чобан | Салат чобан с перцем и зеленью / Choban salad with peppers and herbs | 1 | — |
| бараниной плов | Плов с бараниной / Lamb pilaf with carrots | 1 | — |
| нутом плов | Плов с говядиной и нутом / Beef and chickpea pilaf | 1 | — |
| бараниной нута | Суп из нута с бараниной / Chickpea and lamb soup | 1 | — |
| лагман | Лагман с говядиной и овощами / Beef lagman noodle soup | 1 | — |
| ачичук | Ачичук из помидоров с луком / Achichuk tomato and onion salad | 1 | — |
| пита йогуртовым | Пита с курицей и йогуртовым соусом / Chicken pita with yogurt sauce | 1 | — |
| хумусом ролл | Ролл с нутом и хумусом / Chickpea and hummus wrap | 1 | — |
| свекольный хумус | Свекольный хумус / Beet hummus | 1 | — |
| мухаммара | Мухаммара из перца и орехов / Muhammara pepper and walnut dip | 1 | — |
| табуле | Табуле с булгуром / Bulgur tabbouleh | 1 | — |
| фаттуш | Фаттуш с питой / Fattoush pita salad | 1 | — |
| муджадара | Муджадара с чечевицей и рисом / Mujaddara lentils with rice and onions | 1 | — |
| овощами кускус | Кускус с курицей и овощами / Chicken couscous with vegetables | 1 | — |
| миндалем кускус | Кускус с изюмом и миндалём / Couscous with raisins and almonds | 1 | — |
| капрезе | Капрезе с базиликом / Caprese with basil | 1 | — |
| томатами брускетта | Брускетта с томатами и базиликом / Tomato and basil bruschetta | 1 | — |
| пармезаном брускетта | Брускетта с грибами и пармезаном / Mushroom and parmesan bruschetta | 1 | — |
| нисуаз | Нисуаз с тунцом и фасолью / Tuna Nicoise with green beans | 1 | — |
| шопский | Шопский салат с фетой / Shopska salad with feta | 1 | — |
| панцанелла | Панцанелла с огурцом / Panzanella with cucumber | 1 | — |
| гаспачо перца | Гаспачо из томатов и перца / Tomato and pepper gazpacho | 1 | — |
| миндалем брокколи | Салат из брокколи с миндалём / Broccoli almond salad | 1 | — |
| красной тунцом фасолью | Салат с тунцом и красной фасолью / Tuna and kidney bean salad | 1 | — |
| копченым авокадо лососем | Салат с копчёным лососем и авокадо / Smoked salmon and avocado salad | 1 | — |
| фетой чечевицы | Салат из чечевицы с фетой / Lentil salad with feta | 1 | — |
| грушей орехами | Салат с грушей и грецкими орехами / Pear and walnut salad | 1 | — |
| арбуза фетой | Салат из арбуза с фетой / Watermelon feta salad | 1 | — |
| киноа авокадо | Салат с киноа и авокадо / Quinoa and avocado salad | 1 | — |
| лососем рис брокколи | Рис с запечённым лососем и брокколи / Rice with baked salmon and broccoli | 1 | — |
| стручковой треска | Треска с картофелем и стручковой фасолью / Cod with potatoes and green beans | 1 | — |
| грибами булгур | Булгур с курицей и грибами / Bulgur with chicken and mushrooms | 1 | — |
| песто курицей | Паста с курицей и песто / Chicken pesto pasta | 1 | — |
| оливками тунцом паста | Паста с тунцом и оливками / Pasta with tuna and olives | 1 | — |
| чесноком паста креветками | Паста с креветками и чесноком / Garlic shrimp pasta | 1 | — |
| шпинатом паста фетой | Паста со шпинатом и фетой / Spinach and feta pasta | 1 | — |
| томатами баклажанами паста | Паста с баклажанами и томатами / Pasta with eggplant and tomatoes | 1 | — |
| чесноком спагетти | Спагетти с чесноком и оливковым маслом / Spaghetti aglio e olio | 1 | — |
| тыквой ризотто | Ризотто с тыквой / Pumpkin risotto | 1 | — |
| горошком ризотто | Ризотто с зелёным горошком / Green pea risotto | 1 | — |
| сливками картофельный | Картофельный крем-суп со сливками / Creamy potato soup | 1 | — |
| шпината крем | Крем-суп из шпината / Cream of spinach soup | 1 | — |
| цветной пюре капусты | Суп-пюре из цветной капусты / Creamy cauliflower soup | 1 | — |
| семечками тыквенный | Тыквенный суп с морковью и семечками / Pumpkin and carrot soup with seeds | 1 | — |
| перловкой грибной | Грибной суп с перловкой / Mushroom barley soup | 1 | — |
| лососем поке | Поке с запечённым лососем / Baked salmon poke bowl | 1 | — |
| манго поке | Поке с креветками и манго / Shrimp mango poke bowl | 1 | — |
| перцем рисовая лапша | Рисовая лапша с курицей и перцем / Rice noodles with chicken and peppers | 1 | — |
| кунжутом рисовая лапша | Рисовая лапша с креветками и кунжутом / Sesame shrimp rice noodles | 1 | — |
| горошком жареный рис | Жареный рис с яйцом и горошком / Egg fried rice with peas | 1 | — |
| ананасом креветками рис | Рис с ананасом и креветками / Pineapple and shrimp rice | 1 | — |
| боул суши тунцом | Суши-боул с тунцом и огурцом / Tuna and cucumber sushi bowl | 1 | — |
| кешью курица | Курица с кешью и сладким перцем / Cashew chicken with peppers | 1 | — |
| огурцы битые | Битые огурцы с кунжутом / Smashed cucumber salad with sesame | 1 | — |
| корейски морковь | Морковь по-корейски с чесноком / Korean-style carrot salad with garlic | 1 | — |
| курицей кесадилья | Кесадилья с курицей и перцем / Chicken and pepper quesadilla | 1 | — |
| кукурузой кесадилья | Кесадилья с фасолью и кукурузой / Bean and corn quesadilla | 1 | — |
| буррито рисом | Буррито, говядина, с рисом, сыр / Burrito, beef, with rice, cheese | 14 | Буррито с говядиной и рисом / Beef and rice burrito |
| тако треской | Тако с треской и капустой / Cod and cabbage tacos | 1 | — |
| авокадо тост | Тост с авокадо и яйцом / Avocado and egg toast | 1 | — |
| бананом тост | Тост с арахисовой пастой и бананом / Banana peanut butter toast | 1 | — |
| бейгл лососем | Бейгл с лососем и сливочным сыром / Smoked salmon cream cheese bagel | 1 | — |
| огурцом сэндвич | Сэндвич с тунцом и огурцом / Tuna cucumber sandwich | 1 | — |
| горчицей сэндвич | Сэндвич с ветчиной и горчицей / Ham and mustard sandwich | 1 | — |
| черникой овсянка | Овсянка с черникой и миндалём / Blueberry almond oatmeal | 1 | — |
| изюмом овсянка | Овсянка с яблоком и изюмом / Apple raisin oatmeal | 1 | — |
| ленивая клубникой | Ленивая овсянка с йогуртом и клубникой / Strawberry yogurt overnight oats | 1 | — |
| манго пудинг | Чиа-пудинг с манго / Mango chia pudding | 1 | — |
| медом панкейки | Панкейки с бананом и мёдом / Pancakes with banana and honey | 1 | — |
| ягодами панкейки | Панкейки с ягодами и йогуртом / Pancakes with berries and yogurt | 1 | — |
| йогуртом фруктовый салат | Фруктовый салат с йогуртом / Fruit salad with yogurt | 1 | — |
| парфе | Парфе из йогурта, с фруктами / Yogurt parfait, with fruit | 2 | Парфе из греческого йогурта с ягодами / Greek yogurt berry parfait |
| какао банановый | Банановый десерт с какао и творогом / Cocoa banana quark dessert | 1 | — |
| фиников конфеты | Конфеты из фиников с какао и миндалём / Date cocoa and almond truffles | 1 | — |
| beef pork khinkali | Хинкали с говядиной и свининой / Beef and pork khinkali | 1 | — |
| khachapuri adjarian | Хачапури по-аджарски / Adjarian khachapuri | 1 | — |
| pilaf chickpea | Плов с говядиной и нутом / Beef and chickpea pilaf | 1 | — |
| soup tarator | Холодный суп таратор / Tarator cold cucumber soup | 1 | — |
| tabbouleh bulgur | Табуле с булгуром / Bulgur tabbouleh | 1 | — |
| shrimp mango poke | Поке с креветками и манго / Shrimp mango poke bowl | 1 | — |
| blueberry oatmeal | Овсянка с черникой и миндалём / Blueberry almond oatmeal | 1 | — |
| pasta garlic shrimp | Паста с креветками и чесноком / Garlic shrimp pasta | 1 | — |
| egg toast avocado | Тост с авокадо и яйцом / Avocado and egg toast | 1 | — |
| avocado quinoa salad | Салат с киноа и авокадо / Quinoa and avocado salad | 1 | — |
| salmon cheese bagel | Бейгл с лососем и сливочным сыром / Smoked salmon cream cheese bagel | 1 | — |
| banana honey pancakes | Панкейки с бананом и мёдом / Pancakes with banana and honey | 1 | — |
