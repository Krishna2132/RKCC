# RKCC Studio — Ubuntu VirtualBox Installation & Compatibility Guide

Practical setup instructions and verified compatibility findings for running RKCC Studio inside Oracle VirtualBox on Ubuntu 24.04.5 LTS (`x86_64`).

## 1. Compatibility Summary

- **Oracle VirtualBox (`7.2.24r175303`):** Compatible on Ubuntu `24.04.5 LTS` (`x86_64`, Xorg session, `VMSVGA`, 3D acceleration disabled).
- **Windows Hyper-V / VBS Coexistence:** Verified operational on Windows 11 with Hyper-V / VBS enabled via VirtualBox's `NEM` (`WinHvPlatform.dll`) backend. Disabling host security features is not required.
- **VMware Workstation / Player:** Not tested during this verification cycle.

## 2. Recommended Virtual Machine Configuration

| Setting | Minimum Requirement | Verified Recommended Configuration |
|---|---|---|
| Host OS | Windows 10 / 11 (64-bit, virtualization enabled) | Windows 11 (64-bit) |
| Host RAM | 8 GB | 16 GB+ (`4096 MB` guest on 16 GB hosts; `6144 MB` when `> 8 GB` host RAM is free) |
| Virtual CPUs | `2 vCPUs` | `2 vCPUs` (`--paravirtprovider kvm`) on 16 GB Windows Hyper-V hosts |
| Virtual Disk | `30 GB` free host storage | `40 GB` dynamically allocated VDI (SATA AHCI) |
| Firmware | Legacy BIOS | BIOS (`--firmware bios`; EFI stalled at initramfs under NEM) |
| Graphics Controller | `VMSVGA`, `128 MB` VRAM | `VMSVGA`, `128 MB` VRAM, `--accelerate3d off` |
| Display Session | X11 (`Xorg`) | GNOME Xorg (`WaylandEnable=false` in `/etc/gdm3/custom.conf`) |
| Network Adapter | `NAT` | `NAT` (required for Maven dependency resolution and Open VSX HTTPS) |

## 3. Step-by-Step Installation Instructions

### Step 1: Install Oracle VirtualBox on the Windows Host

Install VirtualBox via `winget` (or the installer from `https://www.virtualbox.org/`) and confirm `VBoxManage.exe` and the Guest Additions ISO are available:

```powershell
winget install -e --id Oracle.VirtualBox --accept-source-agreements --accept-package-agreements
& "C:\Program Files\Oracle\VirtualBox\VBoxManage.exe" --version
Test-Path "C:\Program Files\Oracle\VirtualBox\VBoxGuestAdditions.iso"
```

### Step 2: Download and Verify Ubuntu 24.04.5 LTS Desktop ISO

Download `ubuntu-24.04.5.1-desktop-amd64.iso` from `https://releases.ubuntu.com/24.04/` into your `Downloads` folder and verify its SHA-256 checksum (`4DA4A0C9035DA8E68A59A838674E403F0A54472C78A83B4FB7F78D03588F85A7`):

```powershell
Get-FileHash "$env:USERPROFILE\Downloads\ubuntu-24.04.5.1-desktop-amd64.iso" -Algorithm SHA256
```

### Step 3: Create and Configure the Virtual Machine

```powershell
$VM  = "RKCC-Studio-Ubuntu"
$ISO = "$env:USERPROFILE\Downloads\ubuntu-24.04.5.1-desktop-amd64.iso"
$VDI = "$env:USERPROFILE\VirtualBox VMs\$VM\$VM.vdi"

& "C:\Program Files\Oracle\VirtualBox\VBoxManage.exe" createvm --name $VM --ostype Ubuntu24_LTS_64 --register
& "C:\Program Files\Oracle\VirtualBox\VBoxManage.exe" modifyvm $VM `
  --cpus 2 --memory 4096 --vram 128 `
  --graphicscontroller vmsvga --accelerate3d off `
  --firmware bios --paravirtprovider kvm `
  --nic1 nat --clipboard-mode bidirectional

& "C:\Program Files\Oracle\VirtualBox\VBoxManage.exe" createhd --filename $VDI --size 40960 --format VDI
& "C:\Program Files\Oracle\VirtualBox\VBoxManage.exe" storagectl $VM --name "SATA" --add sata --controller IntelAhci
& "C:\Program Files\Oracle\VirtualBox\VBoxManage.exe" storageattach $VM --storagectl "SATA" --port 0 --device 0 --type hdd --medium $VDI
& "C:\Program Files\Oracle\VirtualBox\VBoxManage.exe" storagectl $VM --name "IDE" --add ide
& "C:\Program Files\Oracle\VirtualBox\VBoxManage.exe" storageattach $VM --storagectl "IDE" --port 0 --device 0 --type dvddrive --medium $ISO
& "C:\Program Files\Oracle\VirtualBox\VBoxManage.exe" startvm $VM --type gui
```

### Step 4: Install Ubuntu and VirtualBox Guest Additions

1. Complete the standard Ubuntu Desktop installation and reboot when prompted.
2. Log in to Ubuntu, choose **Devices -> Insert Guest Additions CD Image** in VirtualBox, run the Guest Additions installer, and reboot again.
3. Verify the guest module loaded: `lsmod | grep vboxguest`.

![Ubuntu 24.04.5 LTS Desktop inside VirtualBox](screenshots/virtualbox/01-ubuntu-desktop.png)
*Figure 1: Ubuntu 24.04.5 LTS Desktop running inside Oracle VirtualBox.*

### Step 5: Install Required Dependencies Inside Ubuntu

Open a terminal inside the Ubuntu desktop session and install OpenJDK 21, Apache Maven, Git, Python 3, NASM, GCC, binutils, and the GTK/OpenGL libraries needed by JavaFX:

```bash
sudo apt-get update
sudo apt-get install -y \
  openjdk-21-jdk maven git python3 \
  nasm gcc binutils \
  libgtk-3-0t64 libgl1 mesa-utils libxtst6 libxxf86vm1
```

Configure GDM to start an X11 (`Xorg`) session rather than Wayland so JavaFX renders reliably:

```bash
sudo bash -c 'cat <<EOF > /etc/gdm3/custom.conf
[daemon]
WaylandEnable=false
EOF'
sudo systemctl restart gdm3
```

Log back in and verify the installed toolchain:

```bash
java -version
javac -version
mvn -version
nasm -version
gcc --version | head -n 1
ld --version | head -n 1
```

### Step 6: Clone the RKCC Repository and Select a Branch

```bash
# Official Main (includes modules/javacompiler and modules/studio)
git clone https://github.com/RKCC-Red-King-Technology/RKCC.git ~/rkcc-main

# Or clone the Studio compatibility / marketplace branch:
git clone -b krishna/studio-linux-compatibility https://github.com/Krishna2132/RKCC.git ~/rkcc-studio
```

### Step 7: Build Compiler and Studio Modules

If you cloned the repository containing `modules/javacompiler`, run strict Linux compiler verification and install the local artifact first:

```bash
cd ~/rkcc-main
mvn -B -f modules/javacompiler/pom.xml clean verify -Drkcc.native.required=true
mvn -B -DskipTests -f modules/javacompiler/pom.xml install
```

Build and test RKCC Studio:

```bash
cd ~/rkcc-studio/modules/studio
mvn -B clean verify
python3 -m unittest discover -s scripts -v
```

### Step 8: Launch RKCC Studio

Run RKCC Studio from a terminal inside the Ubuntu graphical session:

```bash
cd ~/rkcc-studio/modules/studio
mvn javafx:run
```

Once Maven dependencies are cached in `~/.m2/repository`, launch offline with `mvn -o javafx:run`. You can also pass a workspace path and view flag:

```bash
mvn -o javafx:run -Djavafx.args="$HOME/my-project --compiler"
mvn -o javafx:run -Djavafx.args="$HOME/my-project --extensions"
```

![RKCC Studio Editor and Toolchain Panel](screenshots/virtualbox/02-studio-editor-toolchain.png)
*Figure 2: RKCC Studio running inside Ubuntu VirtualBox with the code editor, Compiler Tools, and Detected Toolchain.*

![RKCC Studio Generated Assembly View](screenshots/virtualbox/03-studio-assembly-output.png)
*Figure 3: Compiling a numeric Java source file and inspecting generated x86-64 NASM assembly inside Studio.*

![RKCC Studio Open VSX Marketplace](screenshots/virtualbox/04-studio-openvsx-marketplace.png)
*Figure 4: RKCC Studio Extensions Hub browsing live Open VSX Marketplace entries inside VirtualBox.*

## 4. Verified Compatibility Results

| Area | Status | Notes |
|---|---|---|
| VirtualBox `7.2.24` on Windows 11 Hyper-V (`NEM`) | PASS | Clean `37.3 s` cold boot (`2 vCPU / 4096 MB`, BIOS, `3D OFF`); `34.1 s` at `4 vCPU / 6144 MB` when host free RAM was sufficient |
| `modules/javacompiler` strict Linux native suite | PASS (`212/212`) | `0` failures, `0` errors, `0` skipped (`-Drkcc.native.required=true`) |
| Studio Linux ELF64 assembly & execution (`RkccLinuxNativeBuildTest`) | PASS (`4/4`) | Assembled `.asm` with `nasm -f elf64`, linked ELF64 via `ld`, verified real binary execution & exit code in Ubuntu (`0` skipped) |
| JavaFX test lifecycle isolation & UI suites inside Ubuntu Xorg | PARTIAL / PASS | `MarketplaceUiAndSecurityTest` (`3/3`), `ExtensionsHubViewTest` (`2/2`), `JavaFxTestToolkitLifecycleTest` (`1/1`), `StudioUiSurfaceTest` (`1/1`), `CompilerUiIntegrationTest` (`1/1`), `ExtensionResourceIntegrationTest` (`2/2`) passed; `SplitEditorAndUiIntegrationTest` hit `15s` `TimeoutException` under 2-vCPU NEM `SWPipeline` cold load (`10.78 s` standalone) |
| Full Studio Windows build (`mvn clean verify`) | PASS (`90/91`, `1` skipped) | `0` failures, `0` errors; `executesRealElf64BinaryEndToEndOnLinuxWhenNasmAndLdAvailable` skipped on Windows |
| Full Studio Ubuntu build (`mvn clean verify`) | INCOMPLETE / BLOCKED | Subprocess-heavy `CompilerExecutionAndBenchmarkTest` hit 3 `TimeoutException`s under `2 vCPU` Hyper-V/NEM scheduler stalls; live GUI `Compile & Run` ELF64 click-through pending |
| Python extension capture tests | PASS (`6/6`) | Passed on both official main and Studio compatibility branches |
| RKCC Studio GUI startup, editing, and persistence | PASS | RichTextFX syntax highlighting, `Ctrl+S` save, file-watcher reload, fullscreen `F11`, `~/.rkcc-studio` persistence |
| Toolchain detection, diagnostics, Tokens, AST, Assembly, Benchmarking | PASS | Detected OpenJDK `21.0.13.1`, `javac`, `NASM 2.16.01`, `GCC 13.3.0`, and RKCC compilers; benchmark ran 5 iterations |
| Open VSX Marketplace over NAT | PASS | Loaded live catalog (`20` of `26,248` extensions), metadata, icons, and compatibility inspector |
| JavaFX rendering pipeline (`VMSVGA`, `3D OFF`) | PASS (`SWPipeline`) | `ES2Pipeline` fell back cleanly to `SWPipeline` (`vsync: true`) under Mesa `llvmpipe` with smooth UI rendering |

## 5. Known Limitations

- VMware Workstation / Player compatibility was not tested.
- Studio Optimization toolbar controls require a configured compiler capability handshake (`--capabilities-json`).
- Program graph visualizations (`CFG`, call graph, dependency graph) are not yet integrated in the Studio UI (`IR / Analysis` tab reserves this slot).
- `SplitEditorAndUiIntegrationTest` passes standalone (`10.78 s`) under Ubuntu Xorg (`SWPipeline`) and in full Windows verification, yet can exceed its `15 s` stage-show wait during cold full-suite runs on `2 vCPU` Hyper-V/NEM guests.
- Single-pass uninterrupted `mvn clean verify` and live GUI `Compile & Run` ELF64 verification inside VirtualBox (`2 vCPU`, `Hyper-V NEM`) remain pending due to guest CPU scheduler stalls during multi-subprocess compiler tests (`CompilerExecutionAndBenchmarkTest`).

## 6. Troubleshooting

1. **VM hangs at `Begin: Loading essential drivers ...`:** Verify `--firmware bios` is set instead of EFI.
2. **Kernel `rcu_preempt` stall or `modprobe@drm` loop during boot:** Ensure `--accelerate3d off` is configured on `VMSVGA`.
3. **Slow boot or freeze on 16 GB Windows laptops:** Reduce guest allocation to `2 vCPUs` and `4096 MB` RAM so Windows does not heavily page guest memory under `NEM`.
4. **Black desktop or `Unable to open DISPLAY` on launch:** Confirm `WaylandEnable=false` is set in `/etc/gdm3/custom.conf`, restart `gdm3`, and launch `mvn javafx:run` from inside the desktop session. If GNOME fails to start after an unattended install because `/usr/lib/x86_64-linux-gnu/libgtk-3.so.0` links to itself, repair it with:

```bash
sudo ln -sf libgtk-3.so.0.2409.32 /usr/lib/x86_64-linux-gnu/libgtk-3.so.0 && sudo ldconfig
sudo systemctl restart gdm3
```

![Kernel RCU Stall Diagnostic with 3D Acceleration Enabled](screenshots/virtualbox/05-diagnostic-3d-on-stall.png)
*Figure 5: Kernel RCU expedited stall observed when 3D acceleration was enabled under Windows Hyper-V/NEM; fixed by keeping `--accelerate3d off`.*
