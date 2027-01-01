# NiamNiam KBJY · User guide

**Android · 0.78** · [Русский](user-guide.ru.md) · [Download the app](https://github.com/NikitaTestovich/NiamNiam-KBJY/releases/latest) · [Release notes in Russian](releases/v0.78.md)

[First entry](#first-entry) · [Scanner](#scanner) · [Recipes](#recipes) · [History](#history) · [Updates](#updates)

## Getting started

Install the APK from the official release. Look for the mint icon with a scale and a heart. Choose your language and sex, enter your details and set your calorie goal. Tap **Skip** on the fluid step to use a 2,000 ml reference without a personal goal. Enter macros in grams or percentages that add up to 100% and tap **Finish setup**, or select **Skip macros**. Change goals in **Settings → Profile** and appearance in **Settings → Theme**.

Your profile and diary stay on your device. You can search for food, log meals, calculate nutrition and read labels offline.

## Browse the catalog

Open **Settings → Products**. Switch between **Products** and **Prepared dishes**, or enter a name in **Search**. Open a card to see its source and nutrition per 100 g or 100 ml. **Back** returns to the list, then to Settings. To log a portion, choose a meal on the home screen.

In **Settings → Sources and licenses**, open **Where nutrition values come from** for details about foods and recipes. Under **Licenses and notices**, expand a group and select a document. The texts are available offline.

## First entry

1. On **Home**, tap **+** beside the meal you want to log.
2. Search by name, a brand in the name or at least four consecutive digits of a linked barcode. For fat content in a title, try “2.5” or “2,5%”. A single typo after the first letter of a word of five or more letters can return suggestions after literal matches. Equally relevant results are sorted by how often you logged the food. If counts tie, basic catalog cards come first. Tap the star to pin a food to **Favorites** for next time.
3. Enter the number of portions and the weight or volume of one portion. Check the calories and confirm the selected meal. Your search stays in place when you return from **Create**, **Scan** or **Recipe**.

**Example.** If the label says 80 kcal per 100 g and you ate 150 g, the diary should show 120 kcal. Keep the value on the food card at 80 kcal per 100 g.

**Can't find a food?** Tap **Create**. Enter the name, check the unit and enter calories, protein, fat and carbohydrates. When creating another food, check that the new form is empty.

**Water and drinks.** Tap **+** next to **Fluid** to log water. Add a drink with nutritional values to a meal. If its volume is already in your fluid total, avoid logging it again as water.

The catalog includes 1,000 new dish variations. Try searching for “chickpea pita” or “french toast banana strawberries”. Nutrition is estimated per 100 g of the assembled dish. Create your own recipe if you use different proportions. In search, the white rice with peas and carrots entry with added fat is replaced by a recipe using butter. Existing favorites and diary entries keep the original values.

You can skip “with” and “and” in a search. Type “lentils couscous carrots” to find “Lentils with couscous and carrots” ahead of the version with onions.

## Scanner

**Live camera.** On the code or label screen, tap **Live camera** and allow camera access. Tap the preview to focus. If a flash is available, tap **Turn on light**. Hold the code steady for three consecutive matching readings. For a label, tap **Take photo** and hold still. The camera compares the sharpness at the centre of two photos. Check the crop on the selected photo. Tap **Other ways to enter** to go back. Gallery and manual entry remain available without camera access.

**Gallery.** On the label or code screen, tap **Choose photo** and select one image up to 64 MiB. If the file is larger, tap **Choose photo** again and select a smaller file. Check the crop and rotation for labels. Codes are read immediately. After cancelling, you can pick another photo, open the camera or enter details manually. The original stays in your gallery.

You can rotate your device while **Importing photo…** is on screen. The import continues without asking you to select the photo again. Tap **Cancel** to stop the import and return to the input options.

**Barcodes and QR codes.** Tap **Scan** when adding an entry. If a product barcode and a promotional QR code appear together, the scanner prefers the barcode. It does not open QR links. If no product barcode is found in a photo, the scanner also checks for EAN-8 and EAN-13 at different angles. Keep the light margins on both sides of the bars in the frame. If two product codes appear, compare the digits with the package and select the right one.

If thin EAN-13 bars are hard to see in the photo, the scanner tries widening them and checks that two separate strips of the image give the same number. Compare the result with the digits printed below the barcode.

If a QR code on a side panel looks narrow and tilted, the scanner tries to straighten it in the photo. If it still cannot read the code, turn that side toward the camera and keep the light border around the QR code in view.

If a long, narrow photo yields no code, the scanner also checks both ends. If it still finds nothing, move closer and keep the light margins around the code in view.

**GS1 markings.** For Data Matrix starting with identifier 01 and HTTPS Digital Link URLs with /01/ followed by 14 digits, the scanner checks the check digit. It uses the product number without the serial or batch number. Equivalent markings and barcodes produce one result. A multipack may have a different number from a single item.

- For an unknown code, tap **Choose from My foods** and confirm the link, or create a food. Linking a code doesn't log a serving.
- Open a personal food in **My foods**. Below the nutrition information, you can add, replace or unlink a barcode. When entering a code manually, keep leading zeros. Codes can have 8, 12 or 13 digits. Check both food names before transferring a code.

**Nutrition labels**

1. On the new food form, tap **Read nutrition label**. Take a straight-on photo and avoid glare.
2. Tap **Find table** to suggest a crop. Check the edges and tap **Restore previous crop** if needed. You can also drag the corners of the frame to include the heading (per 100 g, per 100 ml or per serving) and all the nutrient rows. If there are two tables, select just one. Rotate the photo if needed. If the rows are slanted, tap **Straighten rows**. Move the slider or tap **Use suggested angle** when available. Check the preview. **Reset angle and edit crop** removes the adjustment and keeps your crop.
   If the table looks trapezoidal because you took the photo at an angle, include all four corners in the crop. Tap **Correct perspective**, drag the handles to the table corners and tap **Preview correction**. If numbers are cut off, tap **Edit corners**. Tap **Return to rectangular crop** to cancel the correction.

   On a curved package, include the entire nutrition line and the heading with the serving basis in the crop. If the edge is shaded, the scanner may read the line again at two scales. If the unit is hidden, turn the package toward the light and take another photo.

   For light numbers on a blue background, try a rectangular crop. Include the per-100-g heading, all three rows and the energy values below them. If the Russian gram symbol «г» next to the protein value is hard to read, the scanner may leave the field blank. Check the decimal points and fill in missing values manually.

3. Tap **Recognize**. Check the units, kcal versus kJ, decimal points and every value against the photo. For per-serving values, check the serving size.

   If the scanner reads more than 1,000 kcal per 100 g, keep the full kJ and kcal line, including parentheses, in the crop. The scanner can reread both numbers on Russian labels. If the field stays blank, check the decimal separator and enter the printed calorie value manually.

   If sucrose appears below total carbohydrates, keep both rows, the per-100-g heading, protein and calories in the crop. For example, if the label lists 56 g of carbohydrates including 43.5 g of sucrose, the carbohydrate field should show 56 g.

   If the app finds a code but cannot read the table, tap **Adjust crop** and select the nutrition table with its heading. You can also tap **Retake**. To look up a product by code, go back and choose **Scan**. The app does not open QR links automatically.

4. **Recognized** means the app read a value. For **Not read**, enter the value from the label. Use total fat and total carbohydrates. Saturated fat and sugars are only parts of those totals. For **Check**, read the explanation below the field and compare the numbers with the photo.
5. If calories differ from the rough estimate based on protein, fat and carbs, check the column and units. If the printed value is correct, tap **I checked the calories**. This hint never changes values or prevents saving. Editing any nutrient triggers another check.
6. If the scanner picked the wrong column, adjust the crop or retake the photo. Verify all numbers before saving.

If the heading spans two lines, include both lines and the first row of numbers in the crop. Check whether the values refer to the dry or prepared product. If the app cannot determine the basis, choose **Per 100** or **Per serving** to match the label.

If the columns are “Per 100 g” and “Per serving (50 g)”, keep both headings and the serving size in the crop. The scanner selects the per-100-g values and checks them against the serving column. This also works with millilitres. If a field stays blank, enter the value printed per 100 g or 100 ml. For “Energy (kJ/kcal)”, keep both pairs of numbers in the crop. In “840/200”, the second number means 200 kcal. If the values disagree, check the calories against the photo.

If the headings disagree, for example “Per 100 g” and “Per serving (50 ml)”, the scanner leaves the nutrition fields blank. Select **Per 100** or **Per serving**, choose **g** or **ml**, and enter all values from the same column. For a serving, also enter the serving size printed on the label. Choose a basis before saving the food.

If the scanner still sees only “Per serving” after rechecking a row with two values for the same nutrient, it leaves the fields blank. Widen the crop to include both headings or enter the values manually.

For small images, the scanner may read the heading and four nutrition rows again. Keep all five lines in the crop. On Russian labels per 100 g, the scanner can recheck a single digit in the fat row when 3 looks like the Cyrillic letter З. Check the result against the label. If the field stays blank, enter the number manually.

On Russian labels headed “100 г продукта содержат” (per 100 g), keep the carbohydrate and calorie rows in the frame. If the first letter of “Калорийность” is hard to read, the scanner may recheck both rows at two sizes. If the readings disagree, check the label and enter any missing values manually.

If a Russian label lists protein, fat and carbohydrates on one line, keep the “100 г продукта” (per 100 g) heading, the entire line including kJ, and the kcal value in parentheses on the next line in the frame. When the scanner can locate both lines, it rereads them separately from the surrounding text to check the decimal separators. Compare each value with the package before saving.

If the text wraps, include the whole paragraph from “Пищевая ценность” (nutrition information) through the kcal value. **Find table** can suggest a crop even if the numbers are hard to see in the preview. If only some fields are filled, check the crop and enter the missing values from the label.

When the table fills most of the photo, **Find table** may keep the full image. Check that the heading and values along the edges are visible. If a second table is in view, drag the corners to exclude it.

If the first search finds no table, the app tries again with more even lighting. Check the suggested crop and compare any filled values with the label.

On a curved wrapper, keep the heading, protein, fat, carbohydrates and both energy lines in the crop. The scanner can retry when a dash touches a number. Check kJ, kcal and the decimal digits against the label.

If the heading sits at the edge of a narrow photo, include it and the nutrient rows. When several tables are printed on a package, crop one block with the total protein, fat and carbohydrates.

If OCR splits the kJ number, the scanner can check the energy row again. Keep both kJ and kcal in the crop together with the nutrient values.

If the kcal value appears in parentheses on a new line, leave a small margin to the right of the kJ value on the previous line. The scanner can reread that area to check the two values against each other. If they disagree, check the calories on the package. Keep the fractional part of the kJ value and the per 100 g or per 100 ml heading in the crop. If calories stay blank, enter the kcal value printed on the label.

If a Russian label lists protein and fat on the first line and carbohydrates and calories on the second, try scanning the full photo. The scanner can check each line separately. If any fields remain blank, tap **Find table** and check that the crop includes “100 г продукта” (per 100 g), both lines in full, and the units. Compare the result with the label.

If a Russian label has an adjacent “Аминокислотный состав” (amino acid profile) table, tap **Find table**. Check that the crop includes “100 г продукта” (per 100 g), the nutrient names and values, kJ and kcal. Keep the amino acid table outside the crop. If protein is blank, enter the grams shown in the nutrition table.

If a crease hides “Белки” (protein) or the number below it, smooth the package and retake the photo of the entire table. The scanner checks grams in the protein column. It ignores percentages elsewhere on the package and the amino acid profile.

If only “per 100 g” or “per 100 ml” was detected, check that the numbers are legible and try a tighter crop. To compare the values with a serving, keep both columns and the serving size in the frame.

If the letter “g” looks like a 9 on a multilingual label, the scanner may enlarge the image to recheck protein and fat. On Polish drink labels, keep all column headings, the serving volume and both energy rows in the frame. Check calories against the per 100 ml column. If a decimal separator is missing, verify the number against the photo before saving.

If the scanner misses a decimal separator, it can enlarge the protein, fat and carbohydrate cells for both 100 ml and one serving. Keep the percentage column visible too. The scanner compares the two amounts against the serving volume and allows for rounding. If a number or unit is still unclear, enter the amount per 100 ml manually.

For a ruled table showing values per 100 g, keep the lines between rows in the crop. The scanner can reread the Russian heading “Белки” (protein) and the number to its right separately. If the field stays blank, check the decimal separator on the package and enter the value manually.

Keep both energy values in the crop, even if kcal comes before kJ. Use total fat for the fat field. For example, if the label says “Fat 34 g, of which saturates 2.4 g”, enter 34 g.

An empty field marked **Check** may offer two readings, such as **Protein · 6.5 g** and **Protein · 65 g**. Compare them with the photo and tap the matching value. The status changes to **Checked**. If both are wrong, type the value yourself. Changing the basis or scanning a new label clears the previous choices.

Some drinks list the nutrients per 100 ml on a single line. The app can read that line again automatically. If only protein and fat were filled in, check the decimal points against the photo and enter carbohydrates from the label. An empty field does not mean zero.

**Suggest to catalog.** If submissions are configured, open your product in **My foods** and tap **Suggest to catalog**. Check its name and nutrition. No codes are included by default. To share codes, compare them with the packaging, select up to eight and review the **Included** list. Approved codes become public. Remove personal details from food and ingredient names before submitting. Recipes never include barcodes.

## Recipes

On **Home**, tap **My foods** next to **Meals**, then **New recipe**. Add ingredients and amounts. Weigh the finished dish without the container and enter its cooked weight. For example, if the finished dish weighs 800 g, a 200 g serving is one quarter of the recipe.

**Save recipe** keeps the recipe in your catalog. When creating a recipe from a meal, enter your portion and tap **Save and add to diary** to log it immediately.

## History

- Open a day in **History** or a meal on **Home**. Tap an entry, adjust the portion, date or meal and save. You can move water entries to another date only.
- Open **Settings → Weight** to record measurements and track changes.
- In **Settings → Reports**, choose the date range and sheets. Tap **Save XLSX** to keep a file or **Share XLSX** to send it. Review the selected sheets for personal data before sharing. You can view the spreadsheet but cannot restore your diary from it.
- **Privacy and storage** lets you clear temporary photos, installers and report copies. Your diary and separately saved reports stay on the device.

## Updates

| Task | Steps |
|---|---|
| Update the app | Open **Settings → Updates → Check for updates → Download and install**. Confirm in Android. Install over the existing official version without uninstalling it. |
| Update foods | Open **Settings → Updates → Dish catalog updates → Check**. Expand **New** and **Corrected**, compare nutrition values and tap **Download** to apply the entire list. If the list changes, review it again. |
| Get notifications | Turn on **Notify me about changes** and allow notifications in Android. The app checks roughly once a day when online. Tap a notification to review changes and decide whether to download them. |

Manual checks are available even with notifications off. If Android refuses an update, keep the app installed. Check whether installation from this source is allowed and make sure you have the official APK.

When a shared catalog update includes barcodes, expand the changes to review added and removed codes. After installation, these codes work offline. If you linked a code to your own food, that food takes priority. Removing your personal link makes the shared match available again.
