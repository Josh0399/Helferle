# 0041 Recipe import from a link or a photo

Status: accepted
Date: 2026-12-19

## Context
Josh wants to bring recipes in from the web and from photos of cookbooks instead of typing them. Most recipe pages
describe their recipe for search engines as schema.org `Recipe` data (JSON-LD), which needs no AI to read. The rest
(pages without data, photos) needs the AI, which sends something off the device (ADR 0006, 0035).

## Decision
- **Link: read offline first, AI second.** `KtorPageFetcher` loads the page, `recipeFromHtml` reads the JSON-LD
  (`@graph`, type lists, steps and sections, ISO durations, nutrition, ingredient lines such as "200 g Mehl" or
  "1 1/2 cups sugar") and gives a `RecipeDraft`. Only if the page has none, and only if the user turned on "Let Claude
  read recipes", the cleaned page text (no scripts, menus, footers, at most 20,000 characters, around the ingredient
  list) goes once to Claude with the forced tool `create_recipe`, which uses the same schema as the cookbook AI tools.
- **Photo:** Claude reads one to three pictures (the gallery or the camera), the same opt-in switch, the same tool.
- **Opt-in switch `recipeAi`** in `AiSettings`, off by default. It is asked with a dialog that says what is sent, is
  switched off with the AI, and is reset when the key changes (like `labelAi`).
- **Nothing is saved by the import.** The result opens the recipe editor as a new, unsaved recipe
  (`RecipeEditorViewModel.beginWith`); leaving it asks before the draft is thrown away. An ingredient whose unit is not
  one of the app's units keeps the unit word in its name and counts as pieces.
- **The fetch is guarded, because the user types or shares the address.** Only http and https, no login in the
  address, no IP addresses (also not as a number such as `2130706433`), no host without a dot and none ending in
  `.local`, `.internal`, `.lan` and the like, only the ports 80, 443, 8080 and 8443. Redirects are followed by hand,
  at most 5, and every target is checked again. The answer is limited to 3 MB and to text pages, with timeouts and one
  retry for network errors and 5xx. The User-Agent is generic; nothing about the user is sent. The last 8 pages are
  kept for 15 minutes in memory.
- `PageFetcher` is an interface, so a fetcher that runs the page in a browser engine can replace the plain one.
- **Share to Helferle:** the activity accepts `text/plain` (ACTION_SEND). The first link in the text opens the import
  sheet in the cookbook with the link filled in. `MainActivity` becomes `singleTask`, so a share reaches the running
  app instead of starting a second one.

- **Steps are cleaned** (`normalizeSteps`) for page data and AI results alike: one step per line, no numbers or bullets,
  inline numbering ("1. a 2. b", only if it counts up from 1) is split, and a paragraph over 260 characters is cut at
  sentence ends. The AI prompt asks for one entry per action.
- **Known foods while typing an ingredient:** the editor suggests matching foods (own foods first, then BLS, with kcal and
  macros per 100 g) and a tap puts the name in. The amount and unit stay as typed. `IngredientSuggester` is an interface
  of the cookbook, `FoodIngredientSuggester` in the food package implements it, so the cookbook does not depend on food.
  There is no stored link between an ingredient and a food yet, so the recipe's nutrition is still typed by hand.

## Consequences
- A public name that points to a private address in the DNS is not caught: the check looks at names and literal
  addresses only. The risk is low for a phone app that shows the result to its own user, and no response body is shown
  except as a recipe. A resolver check would need a platform hook; do it if the fetch ever runs on a server.
- Pages that build their content with a script come back without a recipe. The text step then fails with a hint.
- The AI step costs tokens of the user's key; a 20,000 character page is a few thousand tokens.
- Recipe pictures are deleted after the import when they were taken by the app; picked pictures are not touched.
- Not built: import from a PDF, several recipes from one page, copying the picture of the dish.
