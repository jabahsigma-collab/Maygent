# Maygent Plugin Tutorial

A plugin adds new tools to the agent at runtime. Each plugin is a folder
inside this `plugins/` directory containing a `plugin.py` file.

## Quick start

1. Create a folder, e.g. `plugins/my_plugin/`
2. Create `plugins/my_plugin/plugin.py`
3. Restart Maygent (or run `python run.py --device cli` again).
4. The agent can now use your tool.

## plugin.py template

```python
def register(ctx):
    # ctx.cfg     -> the full config dict
    # ctx.memory  -> SQLite memory object
    # ctx.skills  -> skills manager
    # ctx.register_tool(schema, handler)  -> adds a tool

    schema = {
        "name": "hello_world",
        "description": "Say hello. Use it when the user wants a greeting.",
        "parameters": {
            "type": "object",
            "properties": {
                "name": {"type": "string", "description": "Who to greet"}
            },
            "required": ["name"]
        }
    }

    def handler(args):
        return "Hello, %s!" % args.get("name", "world")

    ctx.register_tool(schema, handler)
```

## Rules

- `schema` follows the OpenAI function-calling JSON Schema style
  (name, description, parameters).
- `handler(args)` receives a dict of arguments and returns a string.
- Tool names must be unique. Use a prefix to avoid collisions.
- Do not print in handlers; return strings instead.
- Keep handlers fast; the agent waits for the result.

## Example plugin

See `plugins/example_plugin/plugin.py` in this directory.
