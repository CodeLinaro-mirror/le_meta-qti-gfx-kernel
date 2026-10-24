DESCRIPTION = "QTI Graphics drivers"
LICENSE = "GPL-2.0-only"
LIC_FILES_CHKSUM = "file://${COREBASE}/meta/files/common-licenses/${LICENSE};md5=801f80980d171dd6425610833a22dbe6"

inherit linux-kernel-base deploy
CLEANBROKEN = "1"

PR = "r0"

DEPENDS = "rsync-native bc-native bison-native unifdef-native"

# Kalama kernel artifacts are exported beside kernel_platform.
KERNEL_PREBUILT_PATH:kalama = "${WORKSPACE}/kernel-${MSM_KERNEL_VERSION}/out/${KERNEL_DEFCONFIG}"

do_compile[depends] += "virtual/kernel:do_shared_workdir"
do_configure[depends] += "virtual/kernel:do_shared_workdir"

# Keep generated files separate from the unpacked sources.
do_compile[cleandirs] += "${WORKDIR}/out/${KERNEL_DEFCONFIG} ${MODULE_OUT}"

# DDK/Bazel build requires network access and lock for parallel safety
do_compile[network] = "1"
do_compile[lockfiles] = "${TMPDIR}/build_modules.lock"

FILESPATH =. "${WORKSPACE}:"
SRC_URI  +=  "file://vendor/qcom/opensource/graphics-kernel/"

KERNEL_VERSION = "${@get_kernelversion_file("${STAGING_KERNEL_BUILDDIR}")}"

# Wrynose (Yocto 6.0): S uses UNPACKDIR
S = "${UNPACKDIR}/vendor/qcom/opensource/graphics-kernel"
EXT_MODULES = "${@os.path.relpath("${S}", "${KERNEL_PLATFORM_PATH}")}"
MODULE_OUT = "${WORKDIR}/module-out/graphics-kernel"

do_configure[noexec] = "1"

do_compile() {
    cd ${KERNEL_PLATFORM_PATH}

    # build_module.sh exposes the top-level EXT_MODULES directory to Bazel.
    # Using the unpacked path avoids replacing kernel_platform/vendor.
    BUILD_CONFIG=${KERNEL_BUILD_CONFIG} \
    EXT_MODULES=${EXT_MODULES} \
    MODULE_OUT=${MODULE_OUT} \
    INPLACE_COMPILE=y \
    ENABLE_DDK_BUILD=true \
    VARIANT=${KERNEL_DEFCONFIG_VARIANT} \
    TARGET_BOARD_PLATFORM=${TARGET_BOARD_PLATFORM} \
    KERNEL_KIT=${KERNEL_PREBUILT_PATH} \
    OUT_DIR=${WORKDIR}/out/${KERNEL_DEFCONFIG} \
    KERNEL_UAPI_HEADERS_DIR=${STAGING_KERNEL_BUILDDIR} \
    ./build/build_module.sh
}

do_install() {
    install -d ${D}${includedir}/linux

    # Wrynose: headers_install.sh is in soc-repo/scripts/
    sed 's+scripts/unifdef+${LOC_UNIFDEF:-$(dirname $0)/unifdef}+g' \
        ${KERNEL_PLATFORM_PATH}/soc-repo/scripts/headers_install.sh \
        > ${WORKDIR}/headers_install.sh

    python3 -u ${S}/gfx_kernel_headers.py \
        --verbose \
        --header_arch arm64 \
        --gen_dir ${D}${includedir} \
        --gfx_include_uapi ${S}/include/uapi/linux/*.h \
        --unifdef $(which unifdef) \
        --headers_install ${WORKDIR}/headers_install.sh

    install -d ${D}${nonarch_base_libdir}/modules/${KERNEL_VERSION}

    install -m 0755 \
        ${MODULE_OUT}/msm_kgsl.ko \
        -D ${D}${nonarch_base_libdir}/modules/${KERNEL_VERSION}

    install -m 0755 \
        ${MODULE_OUT}/Module.symvers \
        -D ${D}${nonarch_base_libdir}/modules/${KERNEL_VERSION}/graphics-kernel/Module.symvers
}

do_deploy() {
    install -d ${DEPLOYDIR}/kernel_modules
    cp -rp \
        ${MODULE_OUT}/msm_kgsl.ko \
        ${DEPLOYDIR}/kernel_modules
}

addtask do_deploy after do_install
FILES:${PN} += "${nonarch_base_libdir}/modules/${KERNEL_VERSION}/*"
FILES:${PN} += "${includedir}/*"
