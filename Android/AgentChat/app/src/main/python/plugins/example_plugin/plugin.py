def register(ctx):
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
        return "Hello, %s! (from the example plugin)" % args.get("name", "world")

    ctx.register_tool(schema, handler)
