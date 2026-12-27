package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.struct.{GpuHandle, GpuHandleKind, GpuStruct, SampledTexture}

import java.lang.foreign.{MemorySegment, ValueLayout}

/** Holds the addresses and the handles of a push to what the open bracket has declared. The validation layer sees neither buffers behind
 * addresses nor images in the table, so nobody else says a word. What a shader reads out of an uploaded buffer is not seen here either. */
private[vulkan] final class VulkanChecks(list: VulkanCommandList) {
  /** transient memory is read back only where time does not matter, or for who observes the list */
  private val refusesTransients = list.device.instance.validation != VulkanValidation.Off
  /** by the types in transient memory */
  private val types = new java.util.IdentityHashMap[GpuStruct[?], VulkanPushType]()
  /** the last push in which a block of transient memory was looked at, by its number in the list */
  private var followedIn = new Array[Long](16)
  private var pushes = 0L

  /** @param memory the constants of a push into `program` */
  def requireGood(program: VulkanProgram, pushed: VulkanPushType, memory: MemorySegment): Unit = {
    pushes += 1
    requireGood(program, pushed, memory, 0L, refuses = true)
  }

  /** @param what is read by the pass itself, not by a shader */
  def requireDeclared(what: String, buffer: VulkanBuffer[?]): Unit = {
    val fault = faultOfRead(buffer)
    if (fault != null) throw new IllegalStateException(s"the list \"${list.label}\": $what is $fault")
  }

  /** @param refuses false for what is looked at only because somebody observes the list: a tool changes nothing in what a program may do */
  private def requireGood(program: VulkanProgram, checked: VulkanPushType, memory: MemorySegment, start: Long, refuses: Boolean): Unit = {
    val handles = checked.handles
    var i = 0
    while (i < handles.length) {
      val place = handles(i)
      val fault = faultOf(place.kind, memory.get(ValueLayout.JAVA_INT, start + place.offset))
      if (fault != null && refuses) refuse(program, place.path, fault)
      i += 1
    }

    val addresses = checked.addresses
    i = 0
    while (i < addresses.length) {
      val place = addresses(i)
      val address = memory.get(ValueLayout.JAVA_LONG, start + place.offset)
      val owner = list.device.addresses.ownerOf(address)
      val fault = if (place.isOutput) faultOfOutput(address, owner) else faultOfAddress(address, owner)
      if (fault != null && refuses) refuse(program, place.path, fault)
      if (fault == null && (refusesTransients || list.isObserved) && (owner eq list.transients)) follow(program, address)
      i += 1
    }
  }

  private def faultOf(kind: GpuHandleKind, handle: Int): String | Null = {
    val index = if (kind == GpuHandleKind.Texture && handle >= 0) SampledTexture.textureOf(GpuHandle(handle)).index else handle
    val fault = list.device.table.fault(kind, index)
    val view = if (fault == null) list.device.table.viewAt(kind, index) else null
    // a fault, or a view of the caller's own
    if (view == null) return fault

    val written = list.declared.writtenPartOf(view)
    val drawn = list.declared.drawnPartOf(view)
    if (kind == GpuHandleKind.StorageImage) {
      if (written == null) undeclared(view.toString, "view") else null
    }
    else if (written != null) s"$index, $view, and the bracket \"${list.bracket}\" writes into $written"
    else if (drawn != null) s"$index, $view, and the pass \"${list.bracket}\" draws into $drawn: it is read after the pass"
    else {
      if (list.isObserved) list.record.used(VulkanRowUse.Samples, view)
      null
    }
  }

  private def faultOfOutput(address: Long, owner: VulkanResource | VulkanTransients | Null): String | Null = owner match {
    case buffer: VulkanBuffer[?] if !buffer.isClosed => if (list.declared.isWritten(buffer)) null else undeclared(buffer.label, "buffer")
    case _: VulkanTransients => "in transient memory, which shaders only read"
    case _ => faultOfOwner(address, owner)
  }

  private def faultOfAddress(address: Long, owner: VulkanResource | VulkanTransients | Null): String | Null = owner match {
    case buffer: VulkanBuffer[?] if !buffer.isClosed => faultOfRead(buffer)
    case transients: VulkanTransients if transients ne list.transients =>
      s"in the transient memory of the list \"${transients.list.label}\", which is good in that list alone"
    case transients: VulkanTransients => if (transients.isWritten(address)) null else "in transient memory that this list has not written"
    case _ => faultOfOwner(address, owner)
  }

  private def faultOfRead(buffer: VulkanBuffer[?]): String | Null = {
    if (list.declared.isRead(buffer)) null
    else if (!list.buffers.isWrittenByCompute(buffer)) {
      if (list.isObserved) list.record.used(VulkanRowUse.Reads, buffer)
      null
    } else s"${buffer.label}, which a bracket of this list has written, and the bracket \"${list.bracket}\" does not declare that it reads it: " +
      "list.reads(buffer) goes before it"
  }

  private def faultOfOwner(address: Long, owner: VulkanResource | VulkanTransients | Null): String | Null = owner match {
    case resource: VulkanResource => if (resource.isClosed) s"${resource.label}, which is closed" else null
    case _ => s"the address 0x${address.toHexString}, and no buffer is there: it is closed, or there was none"
  }

  private def undeclared(what: String, kind: String): String = {
    if (list.declared.pass != null) s"$what, and the pass \"${list.bracket}\" only draws: buffers and storage images are written by compute"
    else s"$what, and the bracket \"${list.bracket}\" does not declare that it writes it: list.writes($kind) goes before it"
  }

  /** the values of the block are held to the same rules, each block once a push */
  private def follow(program: VulkanProgram, address: Long): Unit = {
    val transients = list.transients
    val block = transients.blockAt(address)
    if (block >= followedIn.length) followedIn = java.util.Arrays.copyOf(followedIn, Math.max(transients.blockCount, followedIn.length * 2))
    if (block < 0 || followedIn(block) == pushes) return

    followedIn(block) = pushes
    val checked = types.computeIfAbsent(transients.structOf(block), new VulkanPushType(_))
    if (checked.handles.isEmpty && checked.addresses.isEmpty) return
    val buffer = transients.bufferOf(block)
    var i = 0
    while (i < transients.countOf(block)) {
      requireGood(program, checked, buffer.mapped.nn, transients.addressOf(block) - buffer.address + i.toLong * checked.struct.kind.size, refusesTransients)
      i += 1
    }
  }

  private def refuse(program: VulkanProgram, path: String, fault: String): Nothing = {
    throw new IllegalStateException(s"${program.label}: $path is $fault")
  }
}
