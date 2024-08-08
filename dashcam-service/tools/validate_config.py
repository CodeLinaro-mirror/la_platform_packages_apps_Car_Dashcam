#!/usr/bin/env python3

import subprocess
import sys
import argparse

def validate_config_file(config_file_name, schema_format=None):
    """
    Validates an XML config file against a schema (DTD or XSD) using xmllint.

    Args:
        config_file_name: The name of the config file to validate (located in src/assets/).
        schema_format: The format of the schema file ("dtd" or "xsd"). Defaults to "xsd".
    """

    if schema_format is None:
        schema_format = "xsd"  # Set the default value here

    if schema_format not in ("dtd", "xsd"):
        print("Invalid schema format. Please use 'dtd' or 'xsd'.")
        return

    schema_file_extension = schema_format  # Use the same extension as the format
    schema_path = f"src/assets/config_schema.{schema_file_extension}"
    config_file_path = "src/assets/" + config_file_name

    try:
        if schema_format == "xsd":
            # Validate against XSD schema
            result = subprocess.run(
                ["xmllint", "--noout", "--schema", schema_path, config_file_path],
                capture_output=True,
                text=True
            )
        else:  # schema_format == "dtd"
            # Validate against DTD
            result = subprocess.run(
                ["xmllint", "--noout", "--dtdvalid", schema_path, config_file_path],
                capture_output=True,
                text=True
            )

        if result.returncode == 0:
            print("Validation successful: config.xml is valid!")
        else:
            print("Validation failed:")
            print(result.stderr)

    except FileNotFoundError:
        print(f"Error: File not found - {config_file_path} or {schema_path}")
    except Exception as e:
        print(f"An error occurred during validation: {e}")

if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="Validate an XML config file against a schema.")
    parser.add_argument("config_file_name", help="The name of the config file to validate")
    parser.add_argument("-f", "--format", choices=["dtd", "xsd"], default="xsd",
                        help="The format of the schema file (dtd or xsd)")

    args = parser.parse_args()
    validate_config_file(args.config_file_name, args.format)