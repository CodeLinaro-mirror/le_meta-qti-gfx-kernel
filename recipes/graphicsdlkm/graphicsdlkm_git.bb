DESCRIPTION = "QTI Graphics drivers"
LICENSE = "GPL-2.0-only"
LIC_FILES_CHKSUM = "file://${COREBASE}/meta/files/common-licenses/${LICENSE};md5=801f80980d171dd6425610833a22dbe6"

inherit linux-kernel-base deploy
CLEANBROKEN = "1"

PR = "r0"

DEPENDS = "rsync-native bc-native bison-native unifdef-native"

do_compile[depends] += "virtual/kernel:do_shared_workdir"
do_configure[depends] += "virtual/kernel:do_shared_workdir"

# Wrynose (Yocto 6.0): UNPACKDIR for cleandirs and OUT_DIR
do_compile[cleandirs] += "${UNPACKDIR}/out/${KERNEL_DEFCONFIG}"

# DDK/Bazel build requires network access and lock for parallel safety
do_compile[network] = "1"
do_compile[lockfiles] = "${TMPDIR}/build_modules.lock"

FILESPATH =. "${WORKSPACE}:"
SRC_URI  +=  "file://vendor/qcom/opensource/graphics-kernel/"

KERNEL_VERSION = "${@get_kernelversion_file("${STAGING_KERNEL_BUILDDIR}")}"

# Wrynose (Yocto 6.0): S uses UNPACKDIR
S = "${UNPACKDIR}/vendor/qcom/opensource/graphics-kernel"

do_configure[noexec] = "1"

do_compile() {
    cd ${KERNEL_PLATFORM_PATH}

    # EXT_MODULES + MODULE_OUT must point to WORKSPACE/vendor/...
    # because build_module.sh (Bazel/DDK) traverses UP from EXT_MODULES
    # looking for WORKSPACE.bzlmod/BUILD.bazel — UNPACKDIR is outside
    # the Bazel tree so DDK silently skips it. WORKSPACE/vendor/... IS
    # inside the Bazel tree, matching the working manual build:
    #   EXT_MODULES=../../vendor/qcom/opensource/graphics-kernel
    BUILD_CONFIG=${KERNEL_BUILD_CONFIG} \
    EXT_MODULES=${@os.path.relpath("${WORKSPACE}/vendor/qcom/opensource/graphics-kernel", "${KERNEL_PLATFORM_PATH}")} \
    MODULE_OUT=${WORKSPACE}/vendor/qcom/opensource/graphics-kernel \
    INPLACE_COMPILE=y \
    ENABLE_DDK_BUILD=true \
    VARIANT=${KERNEL_DEFCONFIG_VARIANT} \
    TARGET_BOARD_PLATFORM=${TARGET_BOARD_PLATFORM} \
    KERNEL_KIT=${KERNEL_PREBUILT_PATH} \
    OUT_DIR=${UNPACKDIR}/out/${KERNEL_DEFCONFIG} \
    KERNEL_UAPI_HEADERS_DIR=${STAGING_KERNEL_BUILDDIR} \
    ./build/build_module.sh
}

do_install() {
    install -d ${D}${includedir}/linux

    # Wrynose: headers_install.sh is in soc-repo/scripts/
    sed 's+scripts/unifdef+${LOC_UNIFDEF:-$(dirname $0)/unifdef}+g' \
        ${KERNEL_PLATFORM_PATH}/soc-repo/scripts/headers_install.sh \
        > ${S}/headers_install.sh

    python3 -u ${S}/gfx_kernel_headers.py \
        --verbose \
        --header_arch arm64 \
        --gen_dir ${D}${includedir} \
        --gfx_include_uapi ${S}/include/uapi/linux/*.h \
        --unifdef $(which unifdef) \
        --headers_install ${S}/headers_install.sh

    install -d ${D}${nonarch_base_libdir}/modules/${KERNEL_VERSION}

    # .ko and Module.symvers land in WORKSPACE/vendor/... (MODULE_OUT)
    install -m 0755 \
        ${WORKSPACE}/vendor/qcom/opensource/graphics-kernel/msm_kgsl.ko \
        -D ${D}${nonarch_base_libdir}/modules/${KERNEL_VERSION}

    install -m 0755 \
        ${WORKSPACE}/vendor/qcom/opensource/graphics-kernel/Module.symvers \
        -D ${D}${nonarch_base_libdir}/modules/${KERNEL_VERSION}/graphics-kernel/Module.symvers
}

do_deploy() {
    install -d ${DEPLOYDIR}/kernel_modules
    cp -rp \
        ${WORKSPACE}/vendor/qcom/opensource/graphics-kernel/msm_kgsl.ko \
        ${DEPLOYDIR}/kernel_modules
}

addtask do_deploy after do_install
FILES:${PN} += "${nonarch_base_libdir}/modules/${KERNEL_VERSION}/*"
FILES:${PN} += "${includedir}/*"
