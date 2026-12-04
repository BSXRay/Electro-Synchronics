# libs

Put the **CC:C:EE addon** jar (`computercraft_cee_addon-1.0.0+86f9ab3.jar`, the CEE Electric Computer addon) here before building.
It is only needed at compile time for the optional `ces` Lua API and is not redistributed in this repository.
Without it the build falls back to the API stubs in `src/stubs/java` (used by GitHub Actions); the result is the same mod jar.
