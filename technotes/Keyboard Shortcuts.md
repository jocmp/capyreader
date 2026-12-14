# Keyboard Shortcuts

Hardware keyboard shortcuts (#1597). Press `?` for the overlay; Meta + / shows the same list in the system dialog (`onProvideKeyboardShortcuts`). Both read `shortcutCatalog`.

| Keys                     | Action                              |
|--------------------------|-------------------------------------|
| `j` `n` `→`              | Next article (opens one from the list) |
| `k` `p` `←`              | Previous article                    |
| `o` Enter                | Open article                        |
| `u` Esc                  | Close article                       |
| `b`                      | Show or hide feeds                  |
| `/`                      | Search                              |
| `s` `f`                  | Star                                |
| `m`                      | Read/unread                         |
| `v`                      | Open in browser                     |
| `c`                      | Full content                        |
| Space, Shift + Space, Page Up/Down | Page down/up; at the end of an article, Space opens the next one |
| `↑` `↓`                  | Scroll                              |
| `g` Home, `G` End        | Top, bottom                         |
| `r`                      | Refresh                             |
| Shift + `A`              | Mark all read (asks first if that setting is on) |

The keys follow Google Reader, Feedbin, Inoreader, and Feedly: `j`/`k`, `s`, `m`, `v`, `r`, Shift + `A`, `?`. `n`/`p` came up in the issue as an alternative to `j`/`k`. Letters match by character, not key code, so they land on the printed key on non-US layouts.

## Routing

`MainActivity` routes keys through `KeyboardShortcuts`. Screens register a handler with `KeyboardShortcutHandler`; reader handlers run before list handlers, and a handler returns false to pass an action on. So `j` goes to the next article in the reader and opens the first visible one from the list. Without a registered handler, keys pass through, so Settings and login screens are untouched.

- Once a hardware key is pressed, Android leaves touch mode and Compose focuses the first button. A focused button clicks on Space, which closed the article. So most shortcuts are taken in `dispatchKeyEvent`, before views.
- They are skipped while a text field takes input (`InputMethodManager.isAcceptingText`), so typing in search works.
- Enter, Esc, and arrow keys wait for `onKeyDown`, after views, so a focused button still clicks and arrows still move focus.
- Esc in the search field is eaten by the IME, so `SearchView` takes it in `onInterceptKeyBeforeSoftKeyboard` and clears focus. The next Esc closes search.
- Back doesn't close the article in the two-pane layout, so Esc maps to Close article. With no reader it falls back to Back, but only when something handles Back, so Esc never leaves the app.
- `PageTurnKeys` (E Ink page turn buttons) still runs first when that setting is on.

The overlay is a dialog, which has its own window, so it handles `?` itself to close.

## Not done

- Custom key bindings. The issue suggests them; they would need a settings screen and a stored map.
