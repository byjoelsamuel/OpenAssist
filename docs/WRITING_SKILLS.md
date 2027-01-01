# Writing a skill

A skill declares the phrases it answers and what to do when one matches. It
never touches audio, speech recognition, or the event loop, so you can test it
with a plain function call.

## A minimal skill

```python
from openassist.nlu.base import Intent
from openassist.skills.base import BaseSkill, Response, SkillContext, intent_handler


class CoffeeSkill(BaseSkill):
    name = "coffee"

    def intents(self) -> dict[str, list[str]]:
        return {
            "coffee.brew": [
                "make (me) (a) coffee",
                "start the coffee",
                "brew {cups:number} cups",
            ],
        }

    @intent_handler("coffee.brew")
    def _brew(self, intent: Intent, context: SkillContext) -> Response:
        cups = intent.slot("cups", 1)
        return Response(speech=f"Brewing {cups} cups.")
```

Drop it in `src/openassist/skills/builtin/` and register it in that package's
`register_all`, or ship it as its own pip package (see below).

## Pattern syntax

| Syntax | Meaning |
|---|---|
| `plain words` | Must appear, in order |
| `(the)` | Optional word |
| `(this\|that)` | Optional, either word |
| `{name:type}` | Capture a typed value into a slot |

Slot types:

| Type | Accepts | Yields |
|---|---|---|
| `number` | `7`, `seven`, `twenty five` | `int` |
| `percent` | `40`, `40 percent`, `forty percent` | `int` 0–100 |
| `duration` | `five minutes`, `90 seconds`, `half an hour` | `int` seconds |
| `onoff` | `on`, `off`, `up`, `down`, `lock`, `unlock` | `"on"` or `"off"` |
| `text` | any remaining words | `str` |

Each type constrains the regex *and* validates the captured value. If a value
fails its parser, the pattern does not match at all. That is what keeps
"set a timer for the oven" out of the timer handler rather than passing it
through as nonsense.

Punctuation and filler words (`please`, `um`, `just`) are stripped before
matching, so leave them out of patterns.

Check what you wrote:

```bash
openassist explain "make me a coffee"
```

## Responses

```python
Response(speech="Brewing.")                      # spoken and displayed
Response(speech="It's 22 degrees", display="22°C")  # different written form
Response.error("The kettle isn't connected.")    # success=False
```

`Response.error` is for "I understood you but could not do it". Return it with
a message that says what to fix. Raising an exception also works — the pipeline
catches it, logs it and apologises — but the user learns nothing from that.

## Skills that need configuration

Options come from the user's `config.yaml` under your skill's name:

```yaml
skills:
  coffee:
    enabled: true
    host: 192.168.1.55
```

Read them in `__init__`, and if the skill cannot work, say so rather than
failing later:

```python
class CoffeeSkill(BaseSkill):
    name = "coffee"

    def __init__(self, options: dict | None = None) -> None:
        options = options or {}
        if not options.get("host"):
            self.available = False
            self.unavailable_reason = (
                "Add your kettle's address under skills.coffee.host in config.yaml."
            )
```

An unavailable skill still registers and still appears in `openassist skills`,
marked as not set up, so the user can see it exists and what it needs.

## Credentials

Never read a credential from a file you ship, and never write one to disk.
Take it from the environment:

```python
import os
token = options.get("token") or os.environ.get("OPENASSIST_COFFEE_TOKEN", "")
```

In config the user writes `token: ${ENV:OPENASSIST_COFFEE_TOKEN}`, which is
expanded at load time. The literal value never enters the repository.

## Network access

OpenAssist blocks outbound connections at the socket layer. Loopback and
private LAN addresses work; anything else raises `EgressBlocked`. A skill that
needs a cloud service will not work, and that is the intended behaviour — do
not try to route around the guard. If your device is on the LAN, nothing
special is needed.

## Shipping as a package

Register an entry point and pip install is all a user needs:

```toml
[project.entry-points."openassist.skills"]
coffee = "openassist_coffee:register"
```

```python
def register(registry, config):
    if config.skill_enabled("coffee"):
        registry.register(CoffeeSkill(config.skill_options("coffee")))
```

A skill package that raises on import is logged and skipped, so a broken
third-party skill cannot stop the assistant starting.

## Testing

```python
def test_brew():
    skill = CoffeeSkill({"host": "192.168.1.55"})
    response = skill.handle(Intent(name="coffee.brew", slots={"cups": 2}), SkillContext())
    assert response.success
    assert "2" in response.speech
```

Also assert that your patterns compile and match what you think they match —
a typo in a pattern is the most common bug in a new skill:

```python
def test_patterns():
    matcher = RuleMatcher()
    for name, templates in CoffeeSkill().intents().items():
        matcher.add(name, templates)
    assert matcher.match("make me a coffee").intent.name == "coffee.brew"
```
