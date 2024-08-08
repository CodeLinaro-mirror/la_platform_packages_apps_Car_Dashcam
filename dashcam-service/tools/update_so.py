import os
import shutil
import subprocess

def move_so_files(source_dir, dest_dir):
    """
    Moves all .so files from the source directory to the 'libs' folder
    within the destination directory, organizing them by architecture.
    Also copies the 'common' architecture .so file from out/target.

    Args:
        source_dir: The directory containing the .so files.
        dest_dir: The root directory of your Android app project.
    """

    libs_dir = os.path.join(dest_dir, "dashcam-service/libs")
    os.makedirs(libs_dir, exist_ok=True)

    for root, dirs, files in os.walk(source_dir):
        for file in files:
            if file.endswith(".so"):
                abi = root.split("/")[-1]
                abi_dir = os.path.join(libs_dir, abi)
                os.makedirs(abi_dir, exist_ok=True)

                source_path = os.path.join(root, file)
                destination_path = os.path.join(abi_dir, file)

                shutil.move(source_path, destination_path)
                print(f"Moved {file} to {destination_path}")

if __name__ == "__main__":
    product_name = os.environ.get('TARGET_PRODUCT')

    if product_name:
        print(f"Product name: {product_name}")
    else:
        print("Product name not found in environment variables.")

    # Path to the 'common' architecture .so file
    common_so_path = f"out/target/product/{product_name}/system/lib64/libdashcam.so"

    script_directory = os.path.dirname(os.path.abspath(__file__))
    print(f"Script Directory: {script_directory}")
    source_directory = "out/soong/.intermediates/vendor/auto/embedded/experimental/DashcamPrototype/dashcam-service/libdashcam"
    app_project_directory = script_directory

    # Build libdashcam using mma (make)
    build_result = subprocess.run(["mma", "libdashcam"], cwd=app_project_directory, capture_output=True, text=True)

    if build_result.returncode == 0:
        print("libdashcam built successfully!")
        move_so_files(source_directory, app_project_directory)

        # Copy the 'common' .so file to the 'libs' directory
        common_dest_path = os.path.join(libs_dir, "common/libdashcam.so")
        try:
            shutil.copy2(common_so_path, common_dest_path)
            print(f"Copied common libdashcam.so to {common_dest_path}")
        except FileNotFoundError:
            print(f"Error: common libdashcam.so not found at {common_so_path}")
    else:
        print("Error building libdashcam:")
        print(build_result.stderr)
